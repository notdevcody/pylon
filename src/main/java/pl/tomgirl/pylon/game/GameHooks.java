package pl.tomgirl.pylon.game;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.lwjgl.sdl.SDLClipboard;
import pl.tomgirl.pylon.Platform;
import pl.tomgirl.pylon.Pylon;
import pl.tomgirl.pylon.window.DisplaySdl;
import pl.tomgirl.pylon.window.MainThread;

@SuppressWarnings("unused")
public final class GameHooks {
    public static volatile boolean screenPatchAvailable;
    public static volatile String framebufferClass;

    private GameHooks() {}

    public static String getClipboard() {
        String text = MainThread.call(SDLClipboard::SDL_GetClipboardText);
        return text == null ? "" : text;
    }

    public static void setClipboard(String text) {
        MainThread.run(() -> SDLClipboard.SDL_SetClipboardText(text));
    }

    public static void openLink(URI link) {
        Platform.CURRENT.open(link.toString());
    }

    public static void setIcon() {
        try (InputStream stream = Pylon.class.getResourceAsStream("/icon_256x.png")) {
            if (stream == null) throw new IllegalStateException("Missing default icon");
            BufferedImage image = ImageIO.read(stream);
            if (image == null) throw new IllegalStateException("Unable to decode default icon");
            ByteBuffer pixels = ByteBuffer.allocate(image.getWidth() * image.getHeight() * 4);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int argb = image.getRGB(x, y);
                    pixels.put((byte) (argb >> 16)).put((byte) (argb >> 8));
                    pixels.put((byte) argb).put((byte) (argb >> 24));
                }
            }
            pixels.flip();
            DisplaySdl.instance().setIcon(new ByteBuffer[] { pixels });
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to load default icon", ex);
        }
    }

    public static void beginFrameClear() {
        DisplaySdl.instance().beginFrameClear();
    }

    public static void endFrameClear() {
        DisplaySdl.instance().endFrameClear();
    }

    public static void framebufferBlit() {
        DisplaySdl.instance().framebufferBlit();
    }

    public static void screenOpened(Object screen) {
        DisplaySdl.instance().setTextInputActive(screen != null);
    }
}
