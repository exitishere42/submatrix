package de.exit.submatrix.audio;

import de.exit.submatrix.ui.SpectrumCanvas;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FftProcessorTest {

    @Test
    void silenceProducesZeroBands() {
        FftProcessor fft = new FftProcessor(2048, 44100.0f);
        float[] samples = new float[2048];
        float[] bands = new float[40];

        fft.process(samples, bands);

        for (float b : bands) {
            assertEquals(0.0f, b, 1e-4f, "Silence should produce 0.0 band level");
        }
    }

    @Test
    void lowFrequencySinePeaksInLowerBands() {
        FftProcessor fft = new FftProcessor(2048, 44100.0f);
        float[] samples = new float[2048];
        double freq = 100.0;
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (float) Math.sin(2.0 * Math.PI * freq * i / 44100.0);
        }

        float[] bands = new float[40];
        fft.process(samples, bands);

        int maxIndex = 0;
        for (int i = 1; i < bands.length; i++) {
            if (bands[i] > bands[maxIndex]) {
                maxIndex = i;
            }
        }

        assertTrue(bands[maxIndex] > 0.7f, "100 Hz sine should produce strong peak");
        assertTrue(maxIndex < 20, "100 Hz peak should be in lower (red/yellow) bands, was at " + maxIndex);
    }

    @Test
    void highFrequencySinePeaksInUpperBands() {
        FftProcessor fft = new FftProcessor(2048, 44100.0f);
        float[] samples = new float[2048];
        double freq = 6000.0;
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (float) Math.sin(2.0 * Math.PI * freq * i / 44100.0);
        }

        float[] bands = new float[40];
        fft.process(samples, bands);

        int maxIndex = 0;
        for (int i = 1; i < bands.length; i++) {
            if (bands[i] > bands[maxIndex]) {
                maxIndex = i;
            }
        }

        assertTrue(bands[maxIndex] > 0.7f, "6000 Hz sine should produce strong peak");
        assertTrue(maxIndex > 25, "6000 Hz peak should be in upper (green/white) bands, was at " + maxIndex);
    }

    @Test
    void colorGradientTransitionsFromRedToWhite() {
        Color low = SpectrumCanvas.interpolateFrequencyColor(0.0);
        Color high = SpectrumCanvas.interpolateFrequencyColor(1.0);

        assertTrue(low.getRed() > 0.9 && low.getGreen() < 0.4, "Low frequencies should be red");
        assertTrue(high.getRed() > 0.95 && high.getGreen() > 0.95 && high.getBlue() > 0.95,
                "High frequencies should be white");
    }
}
