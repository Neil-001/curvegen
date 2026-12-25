package dev.curvegen.client;

import dev.curvegen.core.Pieces;
import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.edit.Option;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class CushionOptions {
    private CushionOptions() {}

    private static final List<String> LEVELS =
            Arrays.stream(CushionLevel.values()).map(CushionOptions::name).toList();

    public static String name(CushionLevel level) {
        return "curvegen.cushions." + level.name().toLowerCase(Locale.ROOT);
    }

    public static String off(ShapeSettings s) {
        return !s.is3d() && s.floor ? "curvegen.cushions.not_flat" : null;
    }

    public static DyeColor color(ShapeSettings s) {
        return DyeColor.byName(s.cushionColor, null);
    }

    public static ItemStack icon(DyeColor color) {
        return new ItemStack(Items.CUSHION.pick(
                color != null ? color : ColorIndex.cushion(BlockChoices.CHOICE.get(Pieces.Family.FULL))));
    }

    public static Component colorName(DyeColor color) {
        return color == null
                ? Component.translatable("curvegen.cushions.match")
                : icon(color).getHoverName();
    }

    public static String levelOff(ShapeSettings s) {
        return off(s) != null ? off(s) : s.cushions ? null : "curvegen.cushions.level_off";
    }

    public static Option.Cycler level(ShapeSettings s) {
        return new Option.Cycler(
                "curvegen.cushions.placement",
                levelOff(s),
                LEVELS,
                () -> s.cushionLevel.ordinal(),
                v -> s.cushionLevel = CushionLevel.values()[v]);
    }
}
