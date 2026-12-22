package si.envirowatchsi.rri;

import com.badlogic.gdx.ApplicationLogger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

final class DesktopEventLog implements ApplicationLogger, AutoCloseable {
    private final Logger logger = Logger.getAnonymousLogger();
    private FileHandler fileHandler;

    DesktopEventLog(Path directory) {
        try {
            Files.createDirectories(directory);
            fileHandler = new FileHandler(directory.resolve("desktop-%g.log").toString(), 1024 * 1024, 3, true);
            fileHandler.setEncoding("UTF-8");
            fileHandler.setFormatter(new SimpleFormatter());
            logger.addHandler(fileHandler);
        } catch (IOException | SecurityException exception) {
            close();
            error("Desktop", "Could not open the desktop log directory", exception);
        }
    }

    @Override
    public void log(String tag, String message) {
        log(tag, message, null);
    }

    @Override
    public void log(String tag, String message, Throwable exception) {
        write(Level.INFO, tag, message, exception);
    }

    @Override
    public void error(String tag, String message) {
        error(tag, message, null);
    }

    @Override
    public void error(String tag, String message, Throwable exception) {
        write(Level.SEVERE, tag, message, exception);
    }

    @Override
    public void debug(String tag, String message) {
        debug(tag, message, null);
    }

    @Override
    public void debug(String tag, String message, Throwable exception) {
        write(Level.FINE, tag, message, exception);
    }

    private void write(Level level, String tag, String message, Throwable exception) {
        logger.log(level, "[" + tag + "] " + message, exception);
    }

    @Override
    public void close() {
        if (fileHandler != null) {
            logger.removeHandler(fileHandler);
            fileHandler.close();
            fileHandler = null;
        }
    }
}
