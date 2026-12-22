package si.envirowatchsi.rri;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

import java.nio.file.Path;

public final class DesktopLauncher {
    private DesktopLauncher() {
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("EnviroWatchSI");
        config.setWindowedMode(1000, 650);
        config.useVsync(true);
        Path logs = Path.of(System.getProperty("user.home"), ".envirowatchsi", "logs");
        try (DesktopEventLog eventLog = new DesktopEventLog(logs)) {
            eventLog.log("Desktop", "Application starting");
            try {
                new Lwjgl3Application(new EnviroWatchGame(eventLog), config);
                eventLog.log("Desktop", "Application closed");
            } catch (RuntimeException | Error failure) {
                eventLog.error("Desktop", "Application stopped unexpectedly", failure);
                throw failure;
            }
        }
    }
}
