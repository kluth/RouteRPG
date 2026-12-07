package app.kiloquest.wear;

import static androidx.wear.protolayout.ModifiersBuilders.SEMANTICS_ROLE_BUTTON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.wear.protolayout.ActionBuilders.AndroidActivity;
import androidx.wear.protolayout.ActionBuilders.AndroidBooleanExtra;
import androidx.wear.protolayout.ActionBuilders.LaunchAction;
import androidx.wear.protolayout.DimensionBuilders.DpProp;
import androidx.wear.protolayout.LayoutElementBuilders.Box;
import androidx.wear.protolayout.LayoutElementBuilders.Column;
import androidx.wear.protolayout.LayoutElementBuilders.Text;
import androidx.wear.protolayout.ModifiersBuilders.Clickable;
import androidx.wear.protolayout.ModifiersBuilders.Semantics;
import androidx.wear.tiles.TileBuilders.Tile;
import org.junit.Test;

public final class PausePlannerTileTest {
    private static final String ACTIVITY = "app.kiloquest.wear.WearActivity";
    private static final String RELEASE = "cloud.kluth.kiloquest";
    private static final String DEBUG = RELEASE + ".wear.debug";

    @Test
    public void tileOpensReadOnlyCockpitWithoutAnyTimerArgumentOrPeriodicRefresh() {
        for (String packageName : new String[]{RELEASE, DEBUG}) {
            Tile tile = create(192, packageName);
            assertEquals(PausePlannerTile.RESOURCES_VERSION, tile.getResourcesVersion());
            assertEquals(0, tile.getFreshnessIntervalMillis());
            assertEquals(1, tile.getTileTimeline().getTimelineEntries().size());
            Column content = content(tile);
            Box button = (Box) content.getContents().get(2);
            Clickable clickable = button.getModifiers().getClickable();
            AndroidActivity target = ((LaunchAction) clickable.getOnClick()).getAndroidActivity();
            assertEquals(packageName, target.getPackageName());
            assertEquals(ACTIVITY, target.getClassName());
            assertEquals(1, target.getKeyToExtraMapping().size());
            assertTrue(((AndroidBooleanExtra) target.getKeyToExtraMapping()
                .get(PausePlannerTile.EXTRA_SHOW_COCKPIT)).getValue());
            Box settings = (Box) content.getContents().get(4);
            Clickable settingsClick = settings.getModifiers().getClickable();
            AndroidActivity settingsTarget = ((LaunchAction) settingsClick.getOnClick()).getAndroidActivity();
            assertEquals(packageName, settingsTarget.getPackageName());
            assertEquals(ACTIVITY, settingsTarget.getClassName());
            assertEquals(1, settingsTarget.getKeyToExtraMapping().size());
            assertTrue(((AndroidBooleanExtra) settingsTarget.getKeyToExtraMapping()
                .get(PausePlannerTile.EXTRA_SHOW_INTERVALS)).getValue());
            assertNull(root(tile).getModifiers().getClickable());
        }
    }

    @Test
    public void actionUsesLabelsAccessibleTargetAndRoundSafeWidth() {
        for (int width : new int[]{192, 204, 228}) {
            Column content = content(create(width, RELEASE));
            assertEquals(width * .70f, ((DpProp) content.getWidth()).getValue(), .01);
            assertEquals("Pausen", ((Text) content.getContents().get(0)).getText().getValue());
            Box button = (Box) content.getContents().get(2);
            Clickable clickable = button.getModifiers().getClickable();
            assertEquals(48, clickable.getMinimumClickableHeight().getValue(), .01);
            assertEquals(48, clickable.getMinimumClickableWidth().getValue(), .01);
            Semantics semantics = button.getModifiers().getSemantics();
            assertEquals(SEMANTICS_ROLE_BUTTON, semantics.getRole());
            assertEquals("Pausenplaner öffnen", semantics.getContentDescription().getValue());
            assertEquals("Öffnen", ((Text) button.getContents().get(1)).getText().getValue());
            Box settings = (Box) content.getContents().get(4);
            Clickable settingsClick = settings.getModifiers().getClickable();
            assertEquals(48, settingsClick.getMinimumClickableHeight().getValue(), .01);
            assertEquals(48, ((DpProp) ((Box) settings.getContents().get(0)).getHeight()).getValue(), .01);
            Semantics settingsSemantics = settings.getModifiers().getSemantics();
            assertEquals(SEMANTICS_ROLE_BUTTON, settingsSemantics.getRole());
            assertEquals("Intervalle anpassen", settingsSemantics.getContentDescription().getValue());
            assertEquals("Intervalle", ((Text) settings.getContents().get(1)).getText().getValue());
        }
    }

    @Test
    public void missingAndLargeHostWidthsKeepBothTileActionTargetsUsable() {
        int[] widths = {-1, 0, 279, 280, 320};
        float[] expected = {134f, 134f, 195.3f, 196f, 196f};
        for (int i = 0; i < widths.length; i++) {
            Column content = content(create(widths[i], RELEASE));
            assertEquals("content width at host width " + widths[i], expected[i],
                ((DpProp) content.getWidth()).getValue(), .01);
            for (int index : new int[]{2, 4}) {
                Box button = (Box) content.getContents().get(index);
                Clickable clickable = button.getModifiers().getClickable();
                assertEquals(48, clickable.getMinimumClickableHeight().getValue(), .01);
                assertEquals(48, clickable.getMinimumClickableWidth().getValue(), .01);
                Box reservedTarget = (Box) button.getContents().get(0);
                assertEquals(48, ((DpProp) reservedTarget.getHeight()).getValue(), .01);
            }
        }
    }

    private static Tile create(int width, String packageName) {
        return PausePlannerTile.create(width, packageName, ACTIVITY,
            "Pausen", "Öffnen", "Pausenplaner öffnen", "Intervalle", "Intervalle anpassen");
    }

    private static Column content(Tile tile) {
        return (Column) root(tile).getContents().get(0);
    }

    private static Box root(Tile tile) {
        return (Box) tile.getTileTimeline().getTimelineEntries().get(0).getLayout().getRoot();
    }
}
