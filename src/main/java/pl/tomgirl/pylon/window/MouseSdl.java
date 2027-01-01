package pl.tomgirl.pylon.window;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_MouseButtonEvent;
import org.lwjgl.sdl.SDL_MouseMotionEvent;
import org.lwjgl.sdl.SDL_MouseWheelEvent;
import org.lwjgl.system.MemoryStack;
import pl.tomgirl.pylon.Platform;
import pl.tomgirl.pylon.game.GameHooks;

import static org.lwjgl.sdl.SDLEvents.*;
import static org.lwjgl.sdl.SDLMouse.*;
import static org.lwjgl.sdl.SDLVideo.SDL_GetWindowPosition;
import static org.lwjgl.system.MemoryStack.stackPush;

public class MouseSdl {
    private static final int EVENT_QUEUE_SIZE = 512;
    private static final int BUTTON_COUNT = Integer.SIZE;

    private static final DisplaySdl DISPLAY = DisplaySdl.instance();
    private static final MouseSdl INSTANCE = new MouseSdl();
    private final SDL_MouseButtonEvent buttonEvent = DISPLAY.getEvent().button();
    private final SDL_MouseMotionEvent motionEvent = DISPLAY.getEvent().motion();
    private final SDL_MouseWheelEvent wheelEvent = DISPLAY.getEvent().wheel();
    private final BoundedQueue<Event> events = new BoundedQueue<>(EVENT_QUEUE_SIZE, Event::new);

    private long handle;
    private boolean grabbed;
    private boolean insideWindow;
    private boolean skipMotion;
    private double lastX;
    private double lastY;
    private double accumDx;
    private double accumDy;
    private double accumDz;
    private final boolean[] buttonStates = new boolean[getButtonCount()];

    public void createMouse() {
        handle = DISPLAY.getHandle();
        clearState();
    }

    private void putMouseEvent(byte button, boolean state, long nanos) {
        if (grabbed) {
            putMouseEvent(button, state, 0, 0, 0, nanos);
        } else {
            putMouseEvent(button, state, lastX, lastY, 0, nanos);
        }
    }

    private void putMouseEvent(byte button, boolean state, double x, double y, double wheelDelta, long nanos) {
        Event event = events.claim();
        if (event != null) {
            event.set(button, state, x, y, wheelDelta, nanos);
        }
    }

    private void putMouseMotionEvent(double x, double y, long nanos) {
        Event last = events.peekLast();
        if (last != null && last.button == -1 && last.wheelDelta == 0 && (grabbed || events.size() >= EVENT_QUEUE_SIZE / 2)) {
            if (grabbed) {
                last.x += x;
                last.y += y;
            } else {
                last.x = x;
                last.y = y;
            }

            last.nanos = nanos;
            return;
        }

        putMouseEvent((byte) -1, false, x, y, 0, nanos);
    }

    public void destroyMouse() {
        clearState();
        handle = 0;
    }

    private void reset() {
        events.clear();
        accumDx = accumDy = 0;
    }

    private void clearState() {
        events.clear();
        Arrays.fill(buttonStates, false);
        accumDx = accumDy = accumDz = 0;
        lastX = lastY = 0;
        insideWindow = false;
    }

    void releaseAll(long nanos) {
        for (int button = 0; button < buttonStates.length; button++) {
            if (buttonStates[button]) {
                buttonStates[button] = false;
                putMouseEvent((byte) button, false, nanos);
            }
        }
        insideWindow = false;
    }

    public void pollMouse(PollState state) {
        if (grabbed) {
            state.dx += accumDx;
            state.dy += accumDy;
            state.x += accumDx;
            state.y += accumDy;
        } else {
            state.dx = accumDx;
            state.dy = accumDy;
            state.x = lastX;
            state.y = lastY;
        }
        state.wheelDelta += accumDz;
        accumDx = accumDy = accumDz = 0;
        System.arraycopy(buttonStates, 0, state.buttons, 0, buttonStates.length);
    }

    public Event nextMouseEvent() {
        return events.poll();
    }

    public void setCursorPosition(double x, double y) {
        if (!DISPLAY.isActive()) {
            return;
        }
        lastX = x;
        lastY = y;
        accumDx = accumDy = 0;
        MainThread.run(() -> SDL_WarpMouseInWindow(handle, toSdlX(x), toSdlY(y)));
    }

    public void grabMouse(boolean grab) {
        grabbed = grab;
        MainThread.run(this::updateGrab);
        reset();
        if (!GameHooks.screenPatchAvailable) {
            DISPLAY.setTextInputActive(!grab);
        }
    }

    void updateGrab() {
        boolean grab = grabbed && DISPLAY.isActive();
        skipMotion = grab && Platform.CURRENT == Platform.MACOS;
        if (skipMotion) {
            SDL_PumpEvents();
        }
        SDL_SetWindowRelativeMouseMode(handle, grab);
    }

    void syncCursorPosition() {
        if (!grabbed) {
            return;
        }
        try (MemoryStack ms = stackPush()) {
            FloatBuffer x = ms.mallocFloat(1);
            FloatBuffer y = ms.mallocFloat(1);
            IntBuffer windowX = ms.mallocInt(1);
            IntBuffer windowY = ms.mallocInt(1);
            SDL_GetGlobalMouseState(x, y);
            SDL_GetWindowPosition(handle, windowX, windowY);
            // While grabbed this doesn't move the cursor, it only sets where SDL leaves it when the grab ends
            SDL_WarpMouseInWindow(handle, x.get(0) - windowX.get(0), y.get(0) - windowY.get(0));
        }
    }

    public boolean hasWheel() {
        return true;
    }

    public int getButtonCount() {
        return BUTTON_COUNT;
    }

    public boolean isInsideWindow() {
        return insideWindow;
    }

    public void processMouseEvent(SDL_Event event) {
        switch (event.type()) {
            case SDL_EVENT_MOUSE_BUTTON_UP:
            case SDL_EVENT_MOUSE_BUTTON_DOWN: {
                boolean down = buttonEvent.down();
                long timestamp = buttonEvent.timestamp();
                byte button;
                switch (buttonEvent.button()) {
                    case SDL_BUTTON_RIGHT:
                        button = 1;
                        break;
                    case SDL_BUTTON_MIDDLE:
                        button = 2;
                        break;
                    default:
                        button = (byte) (buttonEvent.button() - 1);
                }

                if (grabbed) {
                    putMouseEvent(button, down, timestamp);
                } else {
                    putMouseEvent(
                        button,
                        down,
                        toLwjglX(buttonEvent.x()),
                        toLwjglY(buttonEvent.y()),
                        0,
                        timestamp
                    );
                }
                if (button >= 0 && button < buttonStates.length) {
                    buttonStates[button] = down;
                }
                break;
            }
            case SDL_EVENT_MOUSE_WHEEL: {
                float yOffset = wheelEvent.y();
                if (yOffset == 0 && Platform.CURRENT == Platform.MACOS) {
                    // MC-121772: macOS turns Shift + wheel into horizontal scrolling, and SDL negates Cocoa's x delta
                    yOffset = -wheelEvent.x();
                }
                if (yOffset == 0) {
                    break;
                }
                accumDz += yOffset;
                if (grabbed) {
                    putMouseEvent((byte) -1, false, 0, 0, yOffset, wheelEvent.timestamp());
                } else {
                    putMouseEvent(
                        (byte) -1,
                        false,
                        toLwjglX(wheelEvent.mouse_x()),
                        toLwjglY(wheelEvent.mouse_y()),
                        yOffset,
                        wheelEvent.timestamp()
                    );
                }
                break;
            }
            case SDL_EVENT_MOUSE_MOTION: {
                if (skipMotion) {
                    // SDL adds unseen cursor movement to the first motion after a grab (libsdl-org/SDL#7918, unfixed in 3.4.22)
                    skipMotion = false;
                    break;
                }
                double x = toLwjglX(motionEvent.x());
                double y = toLwjglY(motionEvent.y());
                double dx = motionEvent.xrel() * (grabbed ? 1 : scaleX());
                double dy = -motionEvent.yrel() * (grabbed ? 1 : scaleY());
                if (!grabbed || dx != 0 || dy != 0) {
                    accumDx += dx;
                    accumDy += dy;
                    lastX = x;
                    lastY = y;
                    long nanos = motionEvent.timestamp();
                    if (grabbed) {
                        putMouseMotionEvent(dx, dy, nanos);
                    } else {
                        putMouseMotionEvent(x, y, nanos);
                    }
                }
                break;
            }
            case SDL_EVENT_WINDOW_MOUSE_ENTER:
                insideWindow = true;
                break;
            case SDL_EVENT_WINDOW_MOUSE_LEAVE:
                insideWindow = false;
                break;
        }
    }

    private float toSdlX(double lwjglX) {
        return (float) (lwjglX / scaleX());
    }

    private float toSdlY(double lwjglY) {
        return (float) ((DISPLAY.getHeight() - 1 - lwjglY) / scaleY() + DISPLAY.paddingTop());
    }

    private double toLwjglX(double sdlX) {
        return sdlX * scaleX();
    }

    private double toLwjglY(double sdlY) {
        return DISPLAY.getHeight() - 1 - (sdlY - DISPLAY.paddingTop()) * scaleY();
    }

    private double scaleX() {
        return (double) DISPLAY.getWidth() / DISPLAY.getWindowWidth();
    }

    private double scaleY() {
        return (double) DISPLAY.getHeight() / DISPLAY.getWindowHeight();
    }

    public static MouseSdl instance() {
        return INSTANCE;
    }

    public static final class PollState {
        public double x;
        public double y;
        public double dx;
        public double dy;
        /// Precise wheel movement in notches. [org.lwjgl.input.Mouse] multiplies it by 120 to report LWJGL2 units.
        public double wheelDelta;
        public final boolean[] buttons;

        public PollState() {
            buttons = new boolean[BUTTON_COUNT];
        }
    }

    public static final class Event {
        public byte button;
        public boolean state;
        public double x;
        public double y;
        /// Precise wheel movement in notches. [org.lwjgl.input.Mouse] multiplies it by 120 to report LWJGL2 units.
        public double wheelDelta;
        public long nanos;

        private Event() {}

        private void set(byte button, boolean state, double x, double y, double wheelDelta, long nanos) {
            this.button = button;
            this.state = state;
            this.x = x;
            this.y = y;
            this.wheelDelta = wheelDelta;
            this.nanos = nanos;
        }
    }
}
