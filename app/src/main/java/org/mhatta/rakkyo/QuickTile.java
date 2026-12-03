package org.mhatta.rakkyo;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * The quick settings tile: connects and disconnects (pauses, unless the
 * user turned "Keep the ports" off), as the button on Home does, and shows
 * the state.  On a locked device the user is asked to unlock first.
 *
 * <p>The tile says only "Rakkyo" and whether it is on, as the notification
 * does; it is in the quick settings panel, which a locked device shows.
 */
public final class QuickTile extends TileService implements TorController.Listener {
    private TorController controller;

    @Override
    public void onCreate() {
        super.onCreate();
        controller = TorController.get(this);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        controller.addListener(this);
    }

    @Override
    public void onStopListening() {
        controller.removeListener(this);
        super.onStopListening();
    }

    public void onStatusChanged(TorController.Status status) {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        final int state;
        final int subtitle;
        switch (status.state) {
        case RUNNING:
            state = Tile.STATE_ACTIVE;
            subtitle = status.dormant ? R.string.status_dormant : R.string.status_connected;
            break;
        case STARTING:
            state = Tile.STATE_ACTIVE;
            subtitle = R.string.status_connecting;
            break;
        case STOPPING:
            state = Tile.STATE_UNAVAILABLE;
            subtitle = R.string.status_stopping;
            break;
        case PAUSED:
            state = Tile.STATE_INACTIVE;
            subtitle = R.string.status_paused;
            break;
        case FAILED:
            state = Tile.STATE_INACTIVE;
            subtitle = R.string.status_failed;
            break;
        default:
            state = Tile.STATE_INACTIVE;
            subtitle = R.string.status_stopped;
            break;
        }
        tile.setState(state);
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(getString(subtitle));
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) {
            unlockAndRun(this::toggle);
        } else {
            toggle();
        }
    }

    private void toggle() {
        final TorController.Status status = controller.status();
        switch (status.state) {
        case STARTING:
        case RUNNING:
            TorService.disconnect(this);
            return;
        case STOPPING:
            return;
        default:
            break;
        }
        // Before the first-run choice, the app explains what it is for.
        if (!new Prefs(this).isOnboarded()) {
            openApp();
            return;
        }
        try {
            TorService.start(this);
        } catch (IllegalStateException e) {
            // ForegroundServiceStartNotAllowedException (Android 12+), should
            // the system not count a tap on the tile as the user's: from the app.
            openApp();
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void openApp() {
        final Intent intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
