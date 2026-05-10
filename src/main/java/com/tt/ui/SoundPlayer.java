package com.tt.ui;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;

public class SoundPlayer {
    private static Clip clickSound;

    static {
        try {
            var soundResource = SoundPlayer.class.getResource("/Click Sound.wav");
            if (soundResource != null) {
                AudioInputStream audioInputStream = AudioSystem.getAudioInputStream(soundResource);
                clickSound = AudioSystem.getClip();
                clickSound.open(audioInputStream);
            } else {
                System.err.println("Error: Click Sound.mp3 resource not found");
            }
        } catch (Exception e) {
            System.err.println("Error loading click sound: " + e.getMessage());
        }
    }

    public static void playClickSound() {
        try {
            if (clickSound != null) {
                clickSound.stop();
                clickSound.setFramePosition(0);
                clickSound.start();
            }
        } catch (Exception e) {
            System.err.println("Error playing click sound: " + e.getMessage());
        }
    }
}

