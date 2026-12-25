package dev.curvegen.client;

import dev.curvegen.core.ShapeSettings;
import dev.curvegen.core.ShapeSettings.CushionLevel;
import dev.curvegen.core.edit.Option;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class CushionOptions {
    private CushionOptions() {}

    private static final List<String> CHOICES = List.of(
            "curvegen.choice.off", name(CushionLevel.HAND), name(CushionLevel.TEMPORARY), name(CushionLevel.COMMANDS));

    public static String name(CushionLevel level) {
        return "curvegen.cushions." + level.name().toLowerCase(Locale.ROOT);
    }

    public static String off(ShapeSettings s) {
        return s.is3d() ? "curvegen.cushions.not_3d" : s.floor ? "curvegen.cushions.not_flat" : null;
    }

    public static ItemStack icon(DyeColor color) {
        return new ItemStack(Items.CUSHION.pick(color));
    }

    public static Option.Cycler option(ShapeSettings s) {
        return new Option.Cycler(
                "curvegen.cushions", off(s), CHOICES, () -> s.cushions ? 1 + s.cushionLevel.ordinal() : 0, v -> {
                    s.cushions = v > 0;
                    if (v > 0) s.cushionLevel = CushionLevel.values()[v - 1];
                });
    }
}
