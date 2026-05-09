package com.tt.ui;

import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;

public final class SoundManager {
    private static MediaPlayer player;

    static {
        try {
            String url = SoundManager.class.getResource("/Click Sound.mp3").toExternalForm();
            Media media = new Media(url);
            player = new MediaPlayer(media);
            player.setVolume(1.0);
            System.out.println("Sound loaded: " + url);
        } catch (Exception e) {
            System.out.println("Sound load failed: " + e.getMessage());
        }
    }

    public static void playClickSound() {
        if (player == null) return;
        try {
            player.stop();
            player.play();
        } catch (Exception e) {
            System.out.println("Play failed: " + e.getMessage());
        }
    }
}




