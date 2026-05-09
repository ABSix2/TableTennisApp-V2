package com.tt;

import com.tt.database.DatabaseManager;
import com.tt.ui.UiTheme;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.stage.Stage;
import javafx.scene.Scene;
import javafx.scene.image.Image;

import java.io.IOException;
import java.time.LocalDate;

public class MainApp extends Application    //Application is the base class for javafx
{                                           //like Object
    @Override
    public void start(Stage stage) throws IOException          //start() acts like main() method for fx
    {                                       //Stage is the word for window

        DatabaseManager.initializeDatabase();
        DatabaseManager.populateSlots();
        DatabaseManager.ensureSlotsForWeek(LocalDate.now());
        DatabaseManager.ensureSlotsForWeek(LocalDate.now().plusWeeks(1));
        DatabaseManager.processLifecycleMaintenance();

        FXMLLoader loader = new FXMLLoader(     //loads the fxml file
                getClass().getResource("/com/tt/login.fxml")
        );

        Scene scene = new Scene(loader.load(), 500, 600);      // hold the components of the fxml file that are loaded
        UiTheme.apply(scene);
        stage.getIcons().add(new Image(getClass().getResourceAsStream("/TableUp icon 2.png")));
        stage.setTitle("TableUp");
        stage.setScene(scene);      // stage is the window
        stage.show();
    }

    public static void main(String[] args)
    {
        launch(args);       // It call starts and starts the MainApp
    }
}
