package de.exit.submatrix;

import de.exit.submatrix.audio.AudioCaptureService;
import de.exit.submatrix.audio.FftProcessor;
import de.exit.submatrix.ui.SpectrumCanvas;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * Frameless, transparent desktop audio spectrum analyser.
 */
public class SubmatrixApp extends Application {

    private static final double DEFAULT_WIDTH = 620.0;
    private static final double DEFAULT_HEIGHT = 180.0;
    private static final int DEFAULT_BANDS = 40;

    private final FftProcessor fftProcessor = new FftProcessor();
    private final AudioCaptureService audioService = new AudioCaptureService();

    private volatile float[] latestBands = new float[DEFAULT_BANDS];
    private double dragOffsetX;
    private double dragOffsetY;
    private boolean positionLocked = false;

    @Override
    public void start(Stage primaryStage) {
        // Hidden utility owner prevents a taskbar icon on Windows/Linux
        Stage ownerStage = new Stage(StageStyle.UTILITY);
        ownerStage.setOpacity(0.0);
        ownerStage.setWidth(1);
        ownerStage.setHeight(1);
        ownerStage.show();

        Stage overlayStage = new Stage(StageStyle.TRANSPARENT);
        overlayStage.initOwner(ownerStage);
        overlayStage.setTitle("submatrix");
        overlayStage.setAlwaysOnTop(true);

        SpectrumCanvas canvas = new SpectrumCanvas(DEFAULT_WIDTH, DEFAULT_HEIGHT, DEFAULT_BANDS);
        StackPane root = new StackPane(canvas);
        root.setStyle("-fx-background-color: transparent;");

        Scene scene = new Scene(root, DEFAULT_WIDTH, DEFAULT_HEIGHT, Color.TRANSPARENT);
        overlayStage.setScene(scene);

        setupDragging(root, overlayStage);
        setupContextMenu(root, canvas, overlayStage, ownerStage);

        overlayStage.show();

        audioService.start(null, fftProcessor.getFftSize(), samples -> {
            float[] bands = new float[canvas.getBandCount()];
            fftProcessor.process(samples, bands);
            latestBands = bands;
        });

        AnimationTimer timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                canvas.updateAndRender(latestBands);
            }
        };
        timer.start();

        overlayStage.setOnCloseRequest(e -> shutdown(timer, ownerStage));
    }

    private void setupDragging(StackPane root, Stage stage) {
        root.setOnMousePressed(event -> {
            if (event.isPrimaryButtonDown() && !positionLocked) {
                dragOffsetX = event.getScreenX() - stage.getX();
                dragOffsetY = event.getScreenY() - stage.getY();
            }
        });
        root.setOnMouseDragged(event -> {
            if (event.isPrimaryButtonDown() && !positionLocked) {
                stage.setX(event.getScreenX() - dragOffsetX);
                stage.setY(event.getScreenY() - dragOffsetY);
            }
        });
    }

    private void setupContextMenu(StackPane root, SpectrumCanvas canvas, Stage overlayStage, Stage ownerStage) {
        ContextMenu menu = new ContextMenu();

        CheckMenuItem alwaysOnTopItem = new CheckMenuItem("Immer im Vordergrund");
        alwaysOnTopItem.setSelected(true);
        alwaysOnTopItem.setOnAction(e -> overlayStage.setAlwaysOnTop(alwaysOnTopItem.isSelected()));

        CheckMenuItem lockItem = new CheckMenuItem("Position sperren");
        lockItem.setOnAction(e -> positionLocked = lockItem.isSelected());

        Menu bandsMenu = new Menu("Balkenanzahl");
        for (int count : new int[]{24, 40, 64}) {
            MenuItem item = new MenuItem(count + " Balken");
            item.setOnAction(e -> {
                canvas.setBandCount(count);
                latestBands = new float[count];
            });
            bandsMenu.getItems().add(item);
        }

        Menu sourceMenu = new Menu("Audio-Quelle");
        for (AudioCaptureService.AudioSource src : audioService.listAvailableSources()) {
            MenuItem item = new MenuItem(src.label());
            item.setOnAction(e -> audioService.start(src, fftProcessor.getFftSize(), samples -> {
                float[] bands = new float[canvas.getBandCount()];
                fftProcessor.process(samples, bands);
                latestBands = bands;
            }));
            sourceMenu.getItems().add(item);
        }

        MenuItem exitItem = new MenuItem("Beenden");
        exitItem.setOnAction(e -> {
            audioService.stop();
            overlayStage.close();
            ownerStage.close();
            Platform.exit();
        });

        menu.getItems().addAll(alwaysOnTopItem, lockItem, bandsMenu, sourceMenu, new SeparatorMenuItem(), exitItem);
        root.setOnContextMenuRequested(e -> menu.show(root, e.getScreenX(), e.getScreenY()));
    }

    private void shutdown(AnimationTimer timer, Stage ownerStage) {
        timer.stop();
        audioService.stop();
        ownerStage.close();
        Platform.exit();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
