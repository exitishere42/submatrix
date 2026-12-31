package de.exit.submatrix.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Cross-platform audio capture service supporting PC-Sound loopback (Linux PulseAudio/PipeWire
 * monitor and Windows Stereo Mix/loopback mixers) as well as standard microphone/line inputs.
 */
public class AudioCaptureService {

    public static final float SAMPLE_RATE = 44100.0f;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

    private volatile boolean running = false;
    private Thread captureThread;
    private Process linuxProcess;
    private TargetDataLine activeLine;
    private String currentSourceName = "Auto";

    public record AudioSource(String id, String label, boolean linuxMonitor, boolean windowsLoopback, Mixer.Info mixerInfo) {
        @Override
        public String toString() {
            return label;
        }
    }

    public List<AudioSource> listAvailableSources() {
        List<AudioSource> sources = new ArrayList<>();
        if (isLinux()) {
            sources.add(new AudioSource("linux-monitor", "PC-Sound", true, false, null));
        } else if (isWindows()) {
            sources.add(new AudioSource("windows-wasapi", "PC-Sound", false, true, null));
        }

        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        for (Mixer.Info mixerInfo : AudioSystem.getMixerInfo()) {
            Mixer mixer = AudioSystem.getMixer(mixerInfo);
            if (mixer.isLineSupported(info)) {
                String name = mixerInfo.getName();
                sources.add(new AudioSource("mixer:" + name, name, false, false, mixerInfo));
            }
        }
        return sources;
    }

    public String getCurrentSourceName() {
        return currentSourceName;
    }

    public synchronized void start(AudioSource preferredSource, int fftSize, Consumer<float[]> onSamples) {
        stop();
        running = true;

        AudioSource target = preferredSource != null ? preferredSource : pickDefaultSource();
        currentSourceName = target != null ? target.label() : "None";

        captureThread = new Thread(() -> {
            if (target != null && target.linuxMonitor()) {
                runLinuxMonitorLoop(fftSize, onSamples);
            } else if (target != null && target.windowsLoopback()) {
                runWindowsWasapiLoop(fftSize, onSamples);
            } else {
                runJavaSoundLoop(target != null ? target.mixerInfo() : null, fftSize, onSamples);
            }
        }, "submatrix-audio-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    public synchronized void stop() {
        running = false;
        if (activeLine != null) {
            try {
                activeLine.stop();
                activeLine.close();
            } catch (Exception ignored) {
            }
            activeLine = null;
        }
        if (linuxProcess != null) {
            linuxProcess.destroyForcibly();
            linuxProcess = null;
        }
        if (captureThread != null) {
            captureThread.interrupt();
            captureThread = null;
        }
    }

    private AudioSource pickDefaultSource() {
        List<AudioSource> sources = listAvailableSources();
        for (AudioSource src : sources) {
            if (src.linuxMonitor() || src.windowsLoopback()) {
                return src;
            }
            String lower = src.label().toLowerCase(Locale.ROOT);
            if (lower.contains("stereo mix") || lower.contains("stereomix")
                    || lower.contains("loopback") || lower.contains("what u hear")
                    || lower.contains("monitor")) {
                return src;
            }
        }
        return sources.isEmpty() ? null : sources.get(0);
    }

    private void runLinuxMonitorLoop(int fftSize, Consumer<float[]> onSamples) {
        String monitorDevice = resolveLinuxDefaultMonitor();
        String[][] commands = {
                {"parec", "--format=s16le", "--rate=44100", "--channels=1", "--latency-msec=20", "-d", monitorDevice},
                {"parec", "--format=s16le", "--rate=44100", "--channels=1", "--latency-msec=20", "-d", "@DEFAULT_MONITOR@"},
                {"pw-record", "-P", "{ stream.capture.sink=true }", "--format=s16", "--rate=44100", "--channels=1", "-"}
        };
        for (String[] cmd : commands) {
            if (!running) {
                return;
            }
            try {
                linuxProcess = new ProcessBuilder(cmd).start();
                readPcmStream(linuxProcess.getInputStream(), fftSize, onSamples);
            } catch (Exception ignored) {
            }
        }
        if (running) {
            runJavaSoundLoop(null, fftSize, onSamples);
        }
    }

    private String resolveLinuxDefaultMonitor() {
        try {
            Process p = new ProcessBuilder("pactl", "get-default-sink").start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String sink = reader.readLine();
                if (sink != null && !sink.isBlank()) {
                    return sink.trim() + ".monitor";
                }
            }
        } catch (Exception ignored) {
        }
        return "@DEFAULT_MONITOR@";
    }

    private void runJavaSoundLoop(Mixer.Info mixerInfo, int fftSize, Consumer<float[]> onSamples) {
        try {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
            TargetDataLine line = mixerInfo != null
                    ? (TargetDataLine) AudioSystem.getMixer(mixerInfo).getLine(info)
                    : (TargetDataLine) AudioSystem.getLine(info);
            activeLine = line;
            line.open(FORMAT, fftSize * 2);
            line.start();

            byte[] buffer = new byte[fftSize * 2];
            float[] samples = new float[fftSize];

            while (running) {
                int read = line.read(buffer, 0, buffer.length);
                if (read >= 2) {
                    int count = read / 2;
                    for (int i = 0; i < count; i++) {
                        int low = buffer[2 * i] & 0xFF;
                        int high = buffer[2 * i + 1];
                        short val = (short) ((high << 8) | low);
                        samples[i] = val / 32768.0f;
                    }
                    onSamples.accept(samples);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void readPcmStream(InputStream in, int fftSize, Consumer<float[]> onSamples) throws Exception {
        int hopSize = Math.min(1024, fftSize);
        byte[] buffer = new byte[hopSize * 2];
        float[] ring = new float[fftSize];
        while (running) {
            int offset = 0;
            while (offset < buffer.length && running) {
                int read = in.read(buffer, offset, buffer.length - offset);
                if (read < 0) {
                    return;
                }
                offset += read;
            }
            System.arraycopy(ring, hopSize, ring, 0, fftSize - hopSize);
            int writeStart = fftSize - hopSize;
            for (int i = 0; i < hopSize; i++) {
                int low = buffer[2 * i] & 0xFF;
                int high = buffer[2 * i + 1];
                short val = (short) ((high << 8) | low);
                ring[writeStart + i] = val / 32768.0f;
            }
            onSamples.accept(ring);
        }
    }

    private void runWindowsWasapiLoop(int fftSize, Consumer<float[]> onSamples) {
        try {
            java.nio.file.Path exePath = ensureWindowsLoopbackHelper();
            ProcessBuilder pb = new ProcessBuilder(exePath.toAbsolutePath().toString());
            linuxProcess = pb.start();
            readPcmStream(linuxProcess.getInputStream(), fftSize, onSamples);
        } catch (Exception e) {
            if (running) {
                runJavaSoundLoop(null, fftSize, onSamples);
            }
        }
    }

    private java.nio.file.Path ensureWindowsLoopbackHelper() throws Exception {
        java.nio.file.Path tempDir = java.nio.file.Path.of(System.getProperty("java.io.tmpdir"));
        java.nio.file.Path exePath = tempDir.resolve("submatrix-wasapi-v1.exe");
        if (java.nio.file.Files.exists(exePath)) {
            return exePath;
        }
        java.nio.file.Path csPath = tempDir.resolve("submatrix-wasapi-v1.cs");
        java.nio.file.Files.writeString(csPath, WINDOWS_WASAPI_CS, java.nio.charset.StandardCharsets.UTF_8);
        String csc = "C:\\Windows\\Microsoft.NET\\Framework64\\v4.0.30319\\csc.exe";
        Process compile = new ProcessBuilder(csc, "/nologo", "/optimize+", "/out:" + exePath, csPath.toString())
                .redirectErrorStream(true)
                .start();
        compile.waitFor();
        if (!java.nio.file.Files.exists(exePath)) {
            throw new IllegalStateException("Failed to compile WASAPI loopback helper");
        }
        return exePath;
    }

    private static boolean isLinux() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static final String WINDOWS_WASAPI_CS = """
            using System;
            using System.IO;
            using System.Runtime.InteropServices;
            using System.Threading;

            class WasapiLoopback {
                const int CLSCTX_ALL = 23;
                const int AUDCLNT_SHAREMODE_SHARED = 0;
                const int AUDCLNT_STREAMFLAGS_LOOPBACK = 0x00020000;
                const int AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM = unchecked((int)0x80000000);
                const int AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY = 0x08000000;

                [StructLayout(LayoutKind.Sequential)]
                struct WAVEFORMATEX {
                    public ushort wFormatTag;
                    public ushort nChannels;
                    public uint nSamplesPerSec;
                    public uint nAvgBytesPerSec;
                    public ushort nBlockAlign;
                    public ushort wBitsPerSample;
                    public ushort cbSize;
                }

                [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
                class MMDeviceEnumerator {}

                [Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IMMDeviceEnumerator {
                    int NotImpl1();
                    [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice ppDevice);
                }

                [Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IMMDevice {
                    [PreserveSig] int Activate(ref Guid iid, int dwClsCtx, IntPtr pActivationParams, [MarshalAs(UnmanagedType.IUnknown)] out object ppInterface);
                }

                [Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IAudioClient {
                    [PreserveSig] int Initialize(int ShareMode, int StreamFlags, long hnsBufferDuration, long hnsPeriodicity, ref WAVEFORMATEX pFormat, IntPtr AudioSessionGuid);
                    int GetBufferSize(out uint pNumBufferFrames);
                    int GetStreamLatency(out long phnsLatency);
                    int GetCurrentPadding(out uint pNumPaddingFrames);
                    int IsFormatSupported(int ShareMode, ref WAVEFORMATEX pFormat, IntPtr ppClosestMatch);
                    int GetMixFormat(out IntPtr ppDeviceFormat);
                    int GetDevicePeriod(out long phnsDefaultDevicePeriod, out long phnsMinimumDevicePeriod);
                    [PreserveSig] int Start();
                    [PreserveSig] int Stop();
                    int Reset();
                    int SetEventHandle(IntPtr eventHandle);
                    [PreserveSig] int GetService(ref Guid riid, [MarshalAs(UnmanagedType.IUnknown)] out object ppv);
                }

                [Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                interface IAudioCaptureClient {
                    [PreserveSig] int GetBuffer(out IntPtr ppData, out uint pNumFramesToRead, out uint pdwFlags, out ulong pu64DevicePosition, out ulong pu64QPCPosition);
                    [PreserveSig] int ReleaseBuffer(uint NumFramesRead);
                    int GetNextPacketSize(out uint pNumFramesInNextPacket);
                }

                static void Main() {
                    var enumerator = (IMMDeviceEnumerator)new MMDeviceEnumerator();
                    IMMDevice device;
                    enumerator.GetDefaultAudioEndpoint(0, 1, out device);
                    Guid iidClient = typeof(IAudioClient).GUID;
                    object objClient;
                    device.Activate(ref iidClient, CLSCTX_ALL, IntPtr.Zero, out objClient);
                    var client = (IAudioClient)objClient;

                    var fmt = new WAVEFORMATEX {
                        wFormatTag = 1,
                        nChannels = 1,
                        nSamplesPerSec = 44100,
                        wBitsPerSample = 16,
                        nBlockAlign = 2,
                        nAvgBytesPerSec = 88200,
                        cbSize = 0
                    };

                    int flags = AUDCLNT_STREAMFLAGS_LOOPBACK | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
                    int hr = client.Initialize(AUDCLNT_SHAREMODE_SHARED, flags, 200000, 0, ref fmt, IntPtr.Zero);
                    if (hr != 0) return;

                    Guid iidCapture = typeof(IAudioCaptureClient).GUID;
                    object objCapture;
                    client.GetService(ref iidCapture, out objCapture);
                    var capture = (IAudioCaptureClient)objCapture;

                    client.Start();
                    var stdout = Console.OpenStandardOutput();
                    byte[] buf = new byte[65536];
                    while (true) {
                        uint packetSize;
                        capture.GetNextPacketSize(out packetSize);
                        if (packetSize == 0) {
                            Thread.Sleep(5);
                            continue;
                        }
                        while (packetSize > 0) {
                            IntPtr data;
                            uint frames;
                            uint cflags;
                            ulong pos, qpc;
                            capture.GetBuffer(out data, out frames, out cflags, out pos, out qpc);
                            int bytes = (int)frames * 2;
                            if (bytes > 0) {
                                if (bytes > buf.Length) buf = new byte[bytes];
                                if ((cflags & 2) != 0) Array.Clear(buf, 0, bytes);
                                else Marshal.Copy(data, buf, 0, bytes);
                                stdout.Write(buf, 0, bytes);
                            }
                            capture.ReleaseBuffer(frames);
                            capture.GetNextPacketSize(out packetSize);
                        }
                        stdout.Flush();
                    }
                }
            }
            """;
}
