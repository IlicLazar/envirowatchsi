package si.envirowatchsi.rri;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

public final class DesktopLauncher {
    private DesktopLauncher() {
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("EnviroWatchSI");
        config.setWindowedMode(1000, 650);
        config.useVsync(true);
        new Lwjgl3Application(new EnviroWatchGame(), config);
    }
}
