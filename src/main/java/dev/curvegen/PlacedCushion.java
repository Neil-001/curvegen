package dev.curvegen;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public record PlacedCushion(BlockPos cell, int height, Direction side, DyeColor color) {
    private static final double NUDGE = 0.0001;

    public PlacedCushion offset(BlockPos by) {
        return new PlacedCushion(cell.offset(by), height, side, color);
    }

    public BlockPos holder() {
        BlockPos below = height == 0 ? cell.below() : cell;
        return side == null ? below : below.relative(side);
    }

    public Vec3 position() {
        Vec3 at = Vec3.atBottomCenterOf(cell).add(0, height / 16.0, 0);
        return side == null ? at : at.relative(side, NUDGE);
    }

    public AABB box() {
        return EntityTypes.CUSHION.getSpawnAABB(position());
    }

    public CompoundTag save() {
        Vec3 at = position();
        CompoundTag tag = new CompoundTag();
        tag.store("id", Identifier.CODEC, EntityType.getKey(EntityTypes.CUSHION));
        tag.store("Pos", Vec3.CODEC, at);
        tag.store("Rotation", Vec2.CODEC, Vec2.ZERO);
        tag.store("block_pos", BlockPos.CODEC, cell);
        tag.store("color", DyeColor.CODEC, color);
        return tag;
    }

    public String summon(String tag) {
        Vec3 at = position();
        return String.format(
                Locale.ROOT,
                "summon minecraft:cushion %.4f %.4f %.4f {color:\"%s\",block_pos:[I;%d,%d,%d],Tags:[\"%s\"]}",
                at.x,
                at.y,
                at.z,
                color.getSerializedName(),
                cell.getX(),
                cell.getY(),
                cell.getZ(),
                tag);
    }
}
