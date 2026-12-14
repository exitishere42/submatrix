package de.exit.submatrix.ui;

import de.exit.submatrix.audio.FftProcessor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

/**
 * Transparent 60-FPS spectrum bar canvas with Rot -> Gelb -> Grün -> Weiß
 * frequency gradient and per-bar peak-hold indicator lines.
 */
public class SpectrumCanvas extends Canvas {

    private static final double BAR_GAP = 6.0;
    private static final double PEAK_HEIGHT = 2.5;
    private static final double LABEL_HEIGHT = 16.0;
    private static final double MAX_LABELED_FREQ = 150.0;
    private static final Font LABEL_FONT = Font.font("Consolas", 8.0);
    private static final double ATTACK = 0.55;
    private static final double DECAY = 0.14;
    private static final int PEAK_HOLD_FRAMES = 18;
    private static final double PEAK_GRAVITY = 0.015;

    private int bandCount;
    private double[] smoothed;
    private double[] peaks;
    private int[] peakHoldCounters;
    private Color[] bandColors;

    public SpectrumCanvas(double width, double height, int bandCount) {
        super(width, height);
        setBandCount(bandCount);
    }

    public void setBandCount(int bandCount) {
        this.bandCount = Math.max(8, bandCount);
        this.smoothed = new double[this.bandCount];
        this.peaks = new double[this.bandCount];
        this.peakHoldCounters = new int[this.bandCount];
        this.bandColors = new Color[this.bandCount];
        for (int i = 0; i < this.bandCount; i++) {
            double t = this.bandCount == 1 ? 0.0 : (double) i / (this.bandCount - 1);
            this.bandColors[i] = interpolateFrequencyColor(t);
        }
    }

    public int getBandCount() {
        return bandCount;
    }

    /**
     * Updates smoothed bar levels and peak-hold positions from raw [0.0, 1.0] FFT bands.
     */
    public void updateAndRender(float[] rawBands) {
        int count = Math.min(bandCount, rawBands.length);
        for (int i = 0; i < count; i++) {
            double target = Math.max(0.0, Math.min(1.0, rawBands[i]));
            if (target > smoothed[i]) {
                smoothed[i] += (target - smoothed[i]) * ATTACK;
            } else {
                smoothed[i] += (target - smoothed[i]) * DECAY;
            }

            if (smoothed[i] >= peaks[i]) {
                peaks[i] = smoothed[i];
                peakHoldCounters[i] = PEAK_HOLD_FRAMES;
            } else if (peakHoldCounters[i] > 0) {
                peakHoldCounters[i]--;
            } else {
                peaks[i] = Math.max(0.0, peaks[i] - PEAK_GRAVITY);
            }
        }
        render();
    }

    private void render() {
        GraphicsContext gc = getGraphicsContext2D();
        double w = getWidth();
        double h = getHeight();
        gc.clearRect(0, 0, w, h);

        double totalGap = BAR_GAP * (bandCount - 1);
        double barWidth = Math.max(2.0, (w - totalGap) / bandCount);
        double barsBottom = h - LABEL_HEIGHT;
        double usableHeight = barsBottom - PEAK_HEIGHT - 2.0;

        for (int i = 0; i < bandCount; i++) {
            double x = i * (barWidth + BAR_GAP);
            double barHeight = Math.max(2.0, smoothed[i] * usableHeight);
            double y = barsBottom - barHeight;

            Color color = bandColors[i];
            LinearGradient barGradient = new LinearGradient(
                    0, y, 0, barsBottom, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, color.deriveColor(0, 0.9, 1.15, 0.98)),
                    new Stop(1.0, color.deriveColor(0, 1.0, 0.55, 0.85))
            );
            gc.setFill(barGradient);
            gc.fillRoundRect(x, y, barWidth, barHeight, 3.0, 3.0);

            double peakY = barsBottom - (peaks[i] * usableHeight) - PEAK_HEIGHT;
            peakY = Math.max(0.0, Math.min(barsBottom - PEAK_HEIGHT, peakY));
            gc.setFill(color.deriveColor(0, 0.7, 1.25, 1.0));
            gc.fillRoundRect(x, peakY, barWidth, PEAK_HEIGHT, 1.5, 1.5);
        }

        renderFrequencyLabels(gc, barWidth, h);
    }

    private void renderFrequencyLabels(GraphicsContext gc, double barWidth, double h) {
        gc.setFont(LABEL_FONT);
        gc.setTextAlign(TextAlignment.CENTER);
        double labelY = h - 3.0;

        for (int i = 0; i < bandCount; i++) {
            double centerFreq = FftProcessor.getBandCenterFrequency(i, bandCount);
            if (centerFreq > MAX_LABELED_FREQ) {
                break;
            }
            double x = i * (barWidth + BAR_GAP) + barWidth / 2.0;
            String text = String.valueOf(Math.round(centerFreq));

            gc.setFill(Color.rgb(0, 0, 0, 0.8));
            gc.fillText(text, x + 1, labelY + 1);
            gc.setFill(Color.rgb(235, 235, 235, 0.95));
            gc.fillText(text, x, labelY);
        }
    }

    /**
     * Maps normalized frequency position t in [0.0, 1.0] to Red -> Yellow -> Green -> White.
     */
    public static Color interpolateFrequencyColor(double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        Color red = Color.web("#FF3B30");
        Color yellow = Color.web("#FFCC00");
        Color green = Color.web("#34C759");
        Color white = Color.web("#FFFFFF");

        if (clamped < 0.33) {
            return red.interpolate(yellow, clamped / 0.33);
        } else if (clamped < 0.66) {
            return yellow.interpolate(green, (clamped - 0.33) / 0.33);
        } else {
            return green.interpolate(white, (clamped - 0.66) / 0.34);
        }
    }
}
