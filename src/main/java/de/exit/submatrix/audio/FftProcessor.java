package de.exit.submatrix.audio;

/**
 * Computes a Radix-2 FFT with Hann windowing and maps the spectrum
 * onto logarithmically spaced frequency bands.
 */
public class FftProcessor {

    public static final int DEFAULT_FFT_SIZE = 8192;
    public static final float DEFAULT_SAMPLE_RATE = 44100.0f;
    private static final float MIN_FREQ = 12.0f;
    private static final float MAX_FREQ = 16000.0f;
    public static final double BASS_WARP = 1.4;
    private static final float MIN_DB = -68.0f;
    private static final float MAX_DB = -8.0f;

    private final int fftSize;
    private final float sampleRate;
    private final float[] window;
    private final float[] real;
    private final float[] imag;
    private final float[] magnitudes;

    public FftProcessor() {
        this(DEFAULT_FFT_SIZE, DEFAULT_SAMPLE_RATE);
    }

    public FftProcessor(int fftSize, float sampleRate) {
        if (Integer.bitCount(fftSize) != 1 || fftSize < 64) {
            throw new IllegalArgumentException("fftSize must be a power of 2 >= 64");
        }
        this.fftSize = fftSize;
        this.sampleRate = sampleRate;
        this.window = new float[fftSize];
        this.real = new float[fftSize];
        this.imag = new float[fftSize];
        this.magnitudes = new float[fftSize / 2];

        for (int i = 0; i < fftSize; i++) {
            window[i] = (float) (0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (fftSize - 1))));
        }
    }

    public int getFftSize() {
        return fftSize;
    }

    /**
     * Returns the center frequency in Hz for a given band index.
     */
    public static double getBandCenterFrequency(int bandIndex, int bandCount) {
        double logMin = Math.log10(MIN_FREQ);
        double logMax = Math.log10(MAX_FREQ);
        double tLow = Math.pow((double) bandIndex / bandCount, BASS_WARP);
        double tHigh = Math.pow((double) (bandIndex + 1) / bandCount, BASS_WARP);
        double fLow = Math.pow(10.0, logMin + (logMax - logMin) * tLow);
        double fHigh = Math.pow(10.0, logMin + (logMax - logMin) * tHigh);
        return Math.sqrt(fLow * fHigh);
    }

    /**
     * Processes PCM samples in [-1.0, 1.0] and writes normalized band levels [0.0, 1.0] into outBands.
     */
    public void process(float[] samples, float[] outBands) {
        if (samples.length < fftSize) {
            throw new IllegalArgumentException("Expected at least " + fftSize + " samples");
        }

        for (int i = 0; i < fftSize; i++) {
            real[i] = samples[i] * window[i];
            imag[i] = 0.0f;
        }

        fft(real, imag);

        int half = fftSize / 2;
        float normFactor = 2.0f / fftSize;
        for (int i = 0; i < half; i++) {
            float re = real[i];
            float im = imag[i];
            float mag = (float) Math.sqrt(re * re + im * im) * normFactor;
            magnitudes[i] = mag;
        }

        mapLogBands(magnitudes, outBands);
    }

    private void mapLogBands(float[] mags, float[] outBands) {
        int bandCount = outBands.length;
        double logMin = Math.log10(MIN_FREQ);
        double logMax = Math.log10(Math.min(MAX_FREQ, sampleRate * 0.48));
        float hzPerBin = sampleRate / fftSize;

        for (int b = 0; b < bandCount; b++) {
            double tLow = Math.pow((double) b / bandCount, BASS_WARP);
            double tHigh = Math.pow((double) (b + 1) / bandCount, BASS_WARP);
            double fLow = Math.pow(10.0, logMin + (logMax - logMin) * tLow);
            double fHigh = Math.pow(10.0, logMin + (logMax - logMin) * tHigh);

            int binStart = Math.max(1, (int) Math.floor(fLow / hzPerBin));
            int binEnd = Math.min(mags.length - 1, Math.max(binStart, (int) Math.ceil(fHigh / hzPerBin)));

            float peak = 0.0f;
            for (int bin = binStart; bin <= binEnd; bin++) {
                if (mags[bin] > peak) {
                    peak = mags[bin];
                }
            }

            float db = (float) (20.0 * Math.log10(Math.max(peak, 1e-7f)));
            float normalized = (db - MIN_DB) / (MAX_DB - MIN_DB);
            outBands[b] = Math.max(0.0f, Math.min(1.0f, normalized));
        }
    }

    private static void fft(float[] re, float[] im) {
        int n = re.length;
        int j = 0;
        for (int i = 0; i < n; i++) {
            if (i < j) {
                float tr = re[i];
                float ti = im[i];
                re[i] = re[j];
                im[i] = im[j];
                re[j] = tr;
                im[j] = ti;
            }
            int m = n >> 1;
            while (m >= 1 && j >= m) {
                j -= m;
                m >>= 1;
            }
            j += m;
        }

        for (int len = 2; len <= n; len <<= 1) {
            double angle = -2.0 * Math.PI / len;
            float wLenRe = (float) Math.cos(angle);
            float wLenIm = (float) Math.sin(angle);
            for (int i = 0; i < n; i += len) {
                float wRe = 1.0f;
                float wIm = 0.0f;
                int half = len >> 1;
                for (int k = 0; k < half; k++) {
                    int even = i + k;
                    int odd = even + half;
                    float tRe = wRe * re[odd] - wIm * im[odd];
                    float tIm = wRe * im[odd] + wIm * re[odd];
                    re[odd] = re[even] - tRe;
                    im[odd] = im[even] - tIm;
                    re[even] += tRe;
                    im[even] += tIm;
                    float nextWRe = wRe * wLenRe - wIm * wLenIm;
                    wIm = wRe * wLenIm + wIm * wLenRe;
                    wRe = nextWRe;
                }
            }
        }
    }
}
