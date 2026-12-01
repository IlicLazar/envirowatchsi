package si.envirowatchsi.rri;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Screen;

final class EnviroWatchGame extends Game {
    @Override
    public void create() {
        setScreen(new MapScreen());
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
