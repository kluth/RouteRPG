package app.kiloquest.wear;

import static androidx.wear.protolayout.ColorBuilders.argb;
import static androidx.wear.protolayout.DimensionBuilders.dp;
import static androidx.wear.protolayout.DimensionBuilders.expand;
import static androidx.wear.protolayout.DimensionBuilders.sp;
import static androidx.wear.protolayout.DimensionBuilders.wrap;
import static androidx.wear.protolayout.LayoutElementBuilders.FONT_WEIGHT_BOLD;
import static androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER;
import static androidx.wear.protolayout.LayoutElementBuilders.TEXT_ALIGN_CENTER;
import static androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER;
import static androidx.wear.protolayout.ModifiersBuilders.SEMANTICS_ROLE_BUTTON;

import static androidx.wear.protolayout.ActionBuilders.booleanExtra;

import androidx.wear.protolayout.ActionBuilders.AndroidActivity;
import androidx.wear.protolayout.ActionBuilders.LaunchAction;
import androidx.wear.protolayout.LayoutElementBuilders.Box;
import androidx.wear.protolayout.LayoutElementBuilders.Column;
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle;
import androidx.wear.protolayout.LayoutElementBuilders.Spacer;
import androidx.wear.protolayout.LayoutElementBuilders.Text;
import androidx.wear.protolayout.ModifiersBuilders.Background;
import androidx.wear.protolayout.ModifiersBuilders.Clickable;
import androidx.wear.protolayout.ModifiersBuilders.Corner;
import androidx.wear.protolayout.ModifiersBuilders.Modifiers;
import androidx.wear.protolayout.ModifiersBuilders.Padding;
import androidx.wear.protolayout.ModifiersBuilders.Semantics;
import androidx.wear.protolayout.TimelineBuilders.Timeline;
import androidx.wear.tiles.TileBuilders.Tile;

/** Static, offline shortcut. Rendering and tapping it never modify the timer. */
final class PausePlannerTile {
    static final String RESOURCES_VERSION = "pause-shortcut-1";
    private static final String OPEN_BUTTON = "open_pause_planner";
    private static final String INTERVALS_BUTTON = "open_pause_intervals";
    static final String EXTRA_SHOW_COCKPIT = "app.kiloquest.wear.SHOW_COCKPIT";
    static final String EXTRA_SHOW_INTERVALS = "app.kiloquest.wear.SHOW_INTERVALS";
    private static final int INK = 0xff0a1217;
    private static final int TILE_BACKGROUND = 0xff000000;
    private static final int WHITE = 0xffedf9f7;
    private static final int SUBTLE = 0xff253c46;
    private static final int TEAL = 0xff79e6d7;

    private PausePlannerTile() {}

    static Tile create(int widthDp, String packageName, String activityName, String title,
            String action, String actionDescription, String intervals, String intervalsDescription) {
        float width = widthDp > 0 ? Math.min(196, widthDp * .70f) : 134;
        AndroidActivity normal = new AndroidActivity.Builder().setPackageName(packageName)
            .setClassName(activityName).addKeyToExtraMapping(EXTRA_SHOW_COCKPIT, booleanExtra(true)).build();
        AndroidActivity settings = new AndroidActivity.Builder().setPackageName(packageName)
            .setClassName(activityName).addKeyToExtraMapping(EXTRA_SHOW_INTERVALS, booleanExtra(true))
            .build();

        Column content = new Column.Builder().setWidth(dp(width)).setHeight(wrap())
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            .addContent(text(title, 14, WHITE, true))
            .addContent(new Spacer.Builder().setHeight(dp(5)).build())
            .addContent(button(OPEN_BUTTON, action, actionDescription, normal, true))
            .addContent(new Spacer.Builder().setHeight(dp(4)).build())
            .addContent(button(INTERVALS_BUTTON, intervals, intervalsDescription, settings, false))
            .build();
        Box root = new Box.Builder().setWidth(expand()).setHeight(expand())
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER).setVerticalAlignment(VERTICAL_ALIGN_CENTER)
            .setModifiers(new Modifiers.Builder()
                .setBackground(new Background.Builder().setColor(argb(TILE_BACKGROUND)).build()).build())
            .addContent(content).build();
        return new Tile.Builder().setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(Timeline.fromLayoutElement(root)).build();
    }

    private static Box button(String id, String label, String description, AndroidActivity target,
            boolean primary) {
        Box minimumTarget = new Box.Builder().setWidth(dp(1)).setHeight(dp(48)).build();
        return new Box.Builder()
            .setWidth(expand()).setHeight(wrap())
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
            .setModifiers(new Modifiers.Builder()
                .setBackground(new Background.Builder().setColor(argb(primary ? TEAL : SUBTLE))
                    .setCorner(new Corner.Builder().setRadius(dp(22)).build()).build())
                .setPadding(new Padding.Builder().setStart(dp(5)).setEnd(dp(5)).build())
                .setSemantics(new Semantics.Builder().setRole(SEMANTICS_ROLE_BUTTON)
                    .setContentDescription(description).build())
                .setClickable(new Clickable.Builder().setId(id)
                    .setOnClick(new LaunchAction.Builder().setAndroidActivity(target).build())
                    .setMinimumClickableHeight(dp(48)).setMinimumClickableWidth(dp(48)).build())
                .build())
            .addContent(minimumTarget).addContent(text(label, 14, primary ? INK : WHITE, true))
            .build();
    }

    private static Text text(String value, int sizeSp, int color, boolean bold) {
        FontStyle.Builder style = new FontStyle.Builder().setSize(sp(sizeSp)).setColor(argb(color));
        if (bold) style.setWeight(FONT_WEIGHT_BOLD);
        return new Text.Builder().setText(value).setFontStyle(style.build()).setMaxLines(2)
            .setMultilineAlignment(TEXT_ALIGN_CENTER).build();
    }
}
