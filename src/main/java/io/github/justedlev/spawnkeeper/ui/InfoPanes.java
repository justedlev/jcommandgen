package io.github.justedlev.spawnkeeper.ui;

import io.github.palexdev.materialfx.controls.MFXScrollPane;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Contents of the dialogs that describe the application.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class InfoPanes {

    private static final double WIDTH = 520;

    static Node about(UiContext context, String website, Runnable showThirdParty) {
        Texts texts = context.texts();
        String version = ReleaseNotice.currentVersion();
        // Twice the shown size, so it stays sharp on high-resolution screens.
        ImageView logo = new ImageView(new Image(
                InfoPanes.class.getResource("/gui/assets/icon.png").toExternalForm(), 96, 96, true, true));
        logo.setFitWidth(48);
        logo.setFitHeight(48);
        Label name = new Label("Spawnkeeper");
        name.getStyleClass().add("brand-name");
        VBox title = new VBox(
                name, caption(version == null ? texts.get("about.development")
                : texts.get("about.version", version))
        );
        HBox header = new HBox(10, logo, title);
        header.setAlignment(Pos.CENTER_LEFT);
        Hyperlink site = link(context, texts.get("about.website"), website);
        Hyperlink license = link(context, texts.get("about.license"), website + "/blob/main/LICENSE");
        Hyperlink thirdParty = new Hyperlink(texts.get("help.third-party"));
        thirdParty.setOnAction(event -> showThirdParty.run());
        return new VBox(
                14, header, text(texts.get("about.description")), text(texts.get("about.features")),
                caption(texts.get("about.copyright")),
                new HBox(12, site, license, thirdParty)
        );
    }

    static Node thirdParty(UiContext context) {
        Texts texts = context.texts();
        VBox rows = new VBox();
        rows.getStyleClass().add("rows");
        for (ThirdParty.Component component : ThirdParty.components()) {
            Label name = new Label(component.name());
            name.getStyleClass().add("section");
            VBox row = new VBox(2, name, new Label(component.license()));
            if (component.noteKey() != null) {
                row.getChildren().add(caption(texts.get(component.noteKey())));
            }
            if (!component.libraries().isEmpty()) {
                row.getChildren().add(caption(String.join(", ", component.libraries())));
            }
            if (!component.url().isEmpty()) {
                row.getChildren().add(link(context, component.url(), component.url()));
            }
            rows.getChildren().add(row);
        }
        MFXScrollPane scroll = new MFXScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setPrefSize(WIDTH, 420);
        return new VBox(12, text(texts.get("third-party.text")), scroll);
    }

    private static Hyperlink link(UiContext context, String text, String url) {
        Hyperlink link = new Hyperlink(text);
        link.setOnAction(event -> context.openDocument().accept(url));
        return link;
    }

    private static Label text(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setPrefWidth(WIDTH);
        return label;
    }

    private static Label caption(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("caption");
        return label;
    }
}
