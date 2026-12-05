package app.kiloquest.wear;

import androidx.concurrent.futures.CallbackToFutureAdapter;
import androidx.wear.protolayout.ResourceBuilders.Resources;
import androidx.wear.tiles.RequestBuilders.ResourcesRequest;
import androidx.wear.tiles.RequestBuilders.TileRequest;
import androidx.wear.tiles.TileBuilders.Tile;
import androidx.wear.tiles.TileService;
import com.google.common.util.concurrent.ListenableFuture;

/** Wear OS requests this local tile while the user browses their tile carousel. */
public final class PausePlannerTileService extends TileService {
    @Override
    protected ListenableFuture<Tile> onTileRequest(TileRequest request) {
        Tile tile = PausePlannerTile.create(request.getDeviceConfiguration().getScreenWidthDp(),
            getPackageName(), WearActivity.class.getName(),
            getString(R.string.pause_tile_title), getString(R.string.pause_tile_open),
            getString(R.string.pause_tile_open_description), getString(R.string.pause_tile_intervals),
            getString(R.string.plan_heading));
        return completed(tile);
    }

    @Override
    protected ListenableFuture<Resources> onTileResourcesRequest(ResourcesRequest request) {
        return completed(new Resources.Builder().setVersion(PausePlannerTile.RESOURCES_VERSION).build());
    }

    private static <T> ListenableFuture<T> completed(T value) {
        return CallbackToFutureAdapter.getFuture(completer -> {
            completer.set(value);
            return "Kilo Quest pause planner tile";
        });
    }
}
