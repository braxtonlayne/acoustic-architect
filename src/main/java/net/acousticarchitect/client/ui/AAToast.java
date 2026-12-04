package net.acousticarchitect.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Short success / error / info notices in the theme's look, shown through vanilla's toast queue (so they stack and
 * slide with the game's own toasts): {@code AAToast.success(title, detail)}, {@code AAToast.error(...)},
 * {@code AAToast.info(...)}. A coloured strip and icon say which kind it is; a hairline along the bottom runs down
 * the time left.
 */
public final class AAToast implements Toast {
    public enum Kind {
        SUCCESS(AATheme.OK, AAIcon.CHECK, 3500L),
        ERROR(AATheme.DANGER, AAIcon.WARNING, 6000L),
        INFO(AATheme.ACCENT, AAIcon.INFO, 3500L);

        final int color;
        final AAIcon icon;
        final long millis;

        Kind(int color, AAIcon icon, long millis) {
            this.color = color;
            this.icon = icon;
            this.millis = millis;
        }
    }

    private static final int WIDTH = 160, HEIGHT = 32;

    private final Kind kind;
    private final Component title;
    @Nullable
    private final Component detail;
    private String titleLine = "";
    private String detailLine = "";
    private boolean prepared;
    private long firstShown = -1;

    public AAToast(Kind kind, Component title, @Nullable Component detail) {
        this.kind = kind;
        this.title = title;
        this.detail = detail;
    }

    public static void success(Component title, @Nullable Component detail) {
        show(new AAToast(Kind.SUCCESS, title, detail));
    }

    public static void error(Component title, @Nullable Component detail) {
        show(new AAToast(Kind.ERROR, title, detail));
    }

    public static void info(Component title, @Nullable Component detail) {
        show(new AAToast(Kind.INFO, title, detail));
    }

    private static void show(AAToast toast) {
        Minecraft.getInstance().getToasts().addToast(toast);
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long timeSinceLastVisible) {
        Font font = toasts.getMinecraft().font;
        if (!prepared) {
            titleLine = AATheme.fit(font, title.getString(), WIDTH - 30);
            detailLine = detail == null ? "" : AATheme.fit(font, detail.getString(), WIDTH - 30);
            prepared = true;
        }
        if (firstShown < 0) {
            firstShown = timeSinceLastVisible;
        }
        double total = kind.millis * toasts.getNotificationDisplayTimeMultiplier();
        double left = Math.max(0.0, 1.0 - (timeSinceLastVisible - firstShown) / total);

        AATheme.rect(g, 1, 1, WIDTH - 1, HEIGHT - 1, 0xFF14171E);
        AATheme.outline(g, 0, 0, WIDTH, HEIGHT, AATheme.BORDER_STRONG);
        AATheme.rect(g, 1, 1, 4, HEIGHT - 1, kind.color);
        kind.icon.draw(g, 10, detailLine.isEmpty() ? 12 : 7, kind.color);
        AATheme.rect(g, 4, HEIGHT - 2, 4 + (int) ((WIDTH - 5) * left), HEIGHT - 1, AATheme.withAlpha(kind.color, 0x80));
        if (detailLine.isEmpty()) {
            AATheme.text(g, font, titleLine, 24, 12, AATheme.TEXT);
        } else {
            AATheme.text(g, font, titleLine, 24, 7, AATheme.TEXT);
            AATheme.text(g, font, detailLine, 24, 18, AATheme.TEXT_DIM);
        }
        g.flush();
        return left > 0.0 ? Visibility.SHOW : Visibility.HIDE;
    }
}
