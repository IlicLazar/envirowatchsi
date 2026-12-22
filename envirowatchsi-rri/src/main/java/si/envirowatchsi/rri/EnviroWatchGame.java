package si.envirowatchsi.rri;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;

final class EnviroWatchGame extends Game {
    private final DesktopEventLog eventLog;

    EnviroWatchGame(DesktopEventLog eventLog) {
        this.eventLog = eventLog;
    }

    @Override
    public void create() {
        Gdx.app.setApplicationLogger(eventLog);
        setScreen(new MapScreen());
        Gdx.app.log("Map", "Map opened");
    }

    @Override
    public void dispose() {
        Screen screen = getScreen();
        super.dispose();
        if (screen != null) {
            screen.dispose();
        }
    }
}
