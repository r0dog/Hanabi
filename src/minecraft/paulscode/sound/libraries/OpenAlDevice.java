package paulscode.sound.libraries;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;

import static org.lwjgl.openal.ALC10.*;

final class OpenAlDevice {
    private static long device;
    private static long context;

    private OpenAlDevice() {}

    static synchronized void create() {
        if (context != 0) {
            return;
        }
        device = alcOpenDevice((java.nio.ByteBuffer) null);
        if (device == 0) {
            throw new IllegalStateException("Unable to open the default OpenAL device");
        }
        try {
            ALCCapabilities capabilities = ALC.createCapabilities(device);
            context = alcCreateContext(device, (java.nio.IntBuffer) null);
            if (context == 0 || !alcMakeContextCurrent(context)) {
                throw new IllegalStateException("Unable to activate the OpenAL context");
            }
            AL.setCurrentProcess(AL.createCapabilities(capabilities));
        } catch (RuntimeException | Error failure) {
            destroy();
            throw failure;
        }
    }

    static synchronized boolean isCreated() {
        return context != 0;
    }

    static synchronized void destroy() {
        if (context != 0) {
            AL.setCurrentProcess(null);
            AL.setCurrentThread(null);
            alcMakeContextCurrent(0);
            alcDestroyContext(context);
            context = 0;
        }
        if (device != 0) {
            alcCloseDevice(device);
            device = 0;
        }
    }
}
