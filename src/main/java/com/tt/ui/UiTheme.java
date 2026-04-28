package com.tt.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ScaleTransition;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.util.Duration;

import java.util.Objects;

public final class UiTheme {

	private static final String STYLESHEET = Objects.requireNonNull(
			UiTheme.class.getResource("/com/tt/tt-theme.css")
	).toExternalForm();

	private UiTheme() {
	}

	public static void apply(Scene scene) {
		if (scene == null) {
			return;
		}

		if (!scene.getStylesheets().contains(STYLESHEET)) {
			scene.getStylesheets().add(STYLESHEET);
		}

		Parent root = scene.getRoot();
		if (root == null) {
			return;
		}

		if (!root.getStyleClass().contains("tt-root")) {
			root.getStyleClass().add("tt-root");
		}

		root.setOpacity(0.0);
		FadeTransition fade = new FadeTransition(Duration.millis(260), root);
		fade.setFromValue(0.0);
		fade.setToValue(1.0);
		fade.play();

		decorate(root);
	}

	private static void decorate(Node node) {
		if (node instanceof Button button) {
			installButtonHover(button);
		}

		if (node instanceof Parent parent) {
			for (Node child : parent.getChildrenUnmodifiable()) {
				decorate(child);
			}
		}
	}

	private static void installButtonHover(Button button) {
		button.setOnMouseEntered(event -> scale(button, 1.04));
		button.setOnMouseExited(event -> scale(button, 1.0));
		button.setOnMousePressed(event -> scale(button, 0.98));
		button.setOnMouseReleased(event -> scale(button, button.isHover() ? 1.04 : 1.0));
	}

	private static void scale(Node node, double targetScale) {
		ScaleTransition transition = new ScaleTransition(Duration.millis(120), node);
		transition.setToX(targetScale);
		transition.setToY(targetScale);
		transition.play();
	}
}

