package com.example;

import com.example.controller.InputController;
import com.example.model.LinkOpener;
import com.example.model.i18n.I18n;
import com.example.view.Backdrop;
import com.example.view.Motion;
import com.example.view.Theme;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Screen;
import javafx.stage.Stage;

public class App extends Application {

    public static void main(String[] args) {
        OpenRequests.collect(args);
        launch(args);
    }

    @Override
    public void start(Stage stage) throws Exception {
        LinkOpener.init(getHostServices());
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/example/view/Main.fxml"), I18n.bundle());
        Parent root = loader.load();
        InputController controller = loader.getController();
        
        Scene scene = new Scene(root);
        
        Image icon = new Image(getClass().getResourceAsStream("/com/example/logo.png"));
        stage.getIcons().add(icon);
        stage.setTitle("TypO");
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        stage.setWidth(Math.min(1200, screen.getWidth() * 0.9));
        stage.setHeight(Math.min(1000, screen.getHeight() * 0.9));
        
        Theme.apply(scene);
        Motion.installPopupAnimations();
        Backdrop.install();
        Motion.fadeSlideIn(root, 12, 0);
        stage.setScene(scene);
        stage.show();
        controller.install(stage);
        Platform.runLater(() -> {
            controller.offerRecovery();
            OpenRequests.setHandler(controller::openFile);
        });
    }
}