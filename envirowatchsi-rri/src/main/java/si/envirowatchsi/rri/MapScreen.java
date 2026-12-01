package si.envirowatchsi.rri;

import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.utils.ScreenUtils;

final class MapScreen extends ScreenAdapter {
    @Override
    public void render(float delta) {
        ScreenUtils.clear(0.09f, 0.15f, 0.14f, 1f);
    }
}
