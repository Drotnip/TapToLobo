package org.taptomuse;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile trigger. */
public class CallTileService extends TileService {
    @Override
    public void onStartListening() {
        Tile t = getQsTile();
        if (t != null) {
            t.setLabel("TapToLobo call");
            t.setState(Tile.STATE_INACTIVE);
            t.updateTile();
        }
    }

    @Override
    public void onClick() {
        CallLauncher.startCall(this, "quick settings tile");
    }
}
