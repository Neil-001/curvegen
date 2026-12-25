package dev.curvegen.client;

import dev.curvegen.CurveGen;
import dev.curvegen.PlacedCushion;
import dev.curvegen.core.CommandReplies;
import dev.curvegen.core.LastPlacement;
import dev.curvegen.net.PlaceBlocksPayload;
import dev.curvegen.net.PlaceCushionsPayload;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class Placement {
    private Placement() {}

    private static final int COMMANDS_PER_TICK = 40;

    private record Placed(
            List<BlockPos> pos,
            List<BlockState> states,
            List<BlockState> old,
            Map<BlockPos, BlockState> nearby,
            List<PlacedCushion> cushions,
            boolean replace,
            String tag) {}

    private static final LastPlacement<Placed> LAST = new LastPlacement<>();
    private static final int NEARBY_LIMIT = 20000;

    private record Command(BlockPos pos, String text) {
        void expectReply() {
            if (pos == null) REPLIES.sent(text);
            else REPLIES.sent(pos.getX(), pos.getY(), pos.getZ());
        }
    }

    private static final ArrayDeque<Command> commandQueue = new ArrayDeque<>();
    private static final CommandReplies REPLIES = new CommandReplies();
    private static boolean sending;

    private static boolean free(BlockState current) {
        return current.isAir() || current.canBeReplaced();
    }

    public static boolean canPlace(Minecraft mc) {
        return mc.player != null && mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    public static void tick(Minecraft mc) {
        if (mc.player != null && mc.getConnection() != null)
            for (int i = 0; i < COMMANDS_PER_TICK && !commandQueue.isEmpty(); i++) {
                Command c = commandQueue.poll();
                c.expectReply();
                sending = true;
                try {
                    mc.getConnection().sendCommand(c.text);
                } finally {
                    sending = false;
                }
            }
        REPLIES.tick();
    }

    public static void commandSent(String command) {
        if (!sending) REPLIES.other(command);
    }

    public static boolean hidesFeedback(Component message, boolean overlay) {
        if (!overlay) return hides(REPLIES, message);
        if (!(message.getContents() instanceof TranslatableContents t)
                || !t.getKey().startsWith("curvegen.")) return false;
        say(message);
        return true;
    }

    static boolean hides(CommandReplies replies, Component message) {
        if (message.getContents() instanceof TranslatableContents t) {
            int[] at = position(t);
            return message.getSiblings().isEmpty()
                    && (at == null
                            ? replies.hidesSuccess(t.getKey())
                            : replies.hidesSuccess(t.getKey(), at[0], at[1], at[2]));
        }
        if (!empty(message) || message.getSiblings().size() != 1) return false;
        Component error = message.getSiblings().get(0);
        if (error.getContents() instanceof TranslatableContents t)
            return error.getSiblings().isEmpty() && replies.hidesFailure(t.getKey());
        List<Component> parts = error.getSiblings();
        return empty(error)
                && !parts.isEmpty()
                && parts.get(parts.size() - 1).getContents() instanceof TranslatableContents t
                && t.getKey().equals(CommandReplies.HERE)
                && error.getStyle().getClickEvent() instanceof ClickEvent.SuggestCommand(String command)
                && (command.startsWith("/setblock ") || command.startsWith("/summon ") || command.startsWith("/kill "))
                && replies.hidesFailure(CommandReplies.HERE);
    }

    private static boolean empty(Component c) {
        return c.getContents() instanceof PlainTextContents plain
                && plain.text().isEmpty();
    }

    private static int[] position(TranslatableContents t) {
        if (!t.getKey().equals(CommandReplies.SUCCESS) || t.getArgs().length != 3) return null;
        int[] at = new int[3];
        try {
            for (int k = 0; k < 3; k++)
                at[k] = t.getArgs()[k] instanceof Number n
                        ? n.intValue()
                        : Integer.parseInt(
                                t.getArgs()[k] instanceof Component c ? c.getString() : String.valueOf(t.getArgs()[k]));
        } catch (NumberFormatException _) {
            return null;
        }
        return at;
    }

    public static void place(
            Minecraft mc,
            List<BlockPos> pos,
            List<BlockState> states,
            List<BlockState> old,
            List<PlacedCushion> cushions,
            boolean replace) {
        place(new Placed(pos, states, old, dependents(mc, pos), cushions, replace, newTag()), "place");
    }

    private static String newTag() {
        return "curvegen_" + Long.toString(System.nanoTime(), 36);
    }

    private static void place(Placed p, String doing) {
        LAST.placed(p);
        send(p.pos, p.states, false, doing);
        sendCushions(p);
    }

    private static void sendCushions(Placed p) {
        if (p.cushions.isEmpty()) return;
        if (!CurveGenClient.platform.canSendToServer(PlaceCushionsPayload.ID)) {
            for (PlacedCushion c : p.cushions) commandQueue.add(new Command(null, c.summon(p.tag)));
            return;
        }
        BlockPos origin = p.pos.getFirst(), back = BlockPos.ZERO.subtract(origin);
        for (int start = 0; start < p.cushions.size(); start += PlaceCushionsPayload.MAX_PER_BATCH) {
            int end = Math.min(p.cushions.size(), start + PlaceCushionsPayload.MAX_PER_BATCH);
            CurveGenClient.platform.sendToServer(new PlaceCushionsPayload(
                    origin,
                    p.cushions.subList(start, end).stream()
                            .map(c -> c.offset(back))
                            .toList(),
                    p.replace));
        }
    }

    private static boolean needsSupport(Minecraft mc, BlockPos p, BlockState state) {
        if (state.isAir() || state.getBlock() instanceof LiquidBlock) return false;
        return state.getBlock() instanceof FallingBlock
                || state.getBlock() instanceof SnowLayerBlock
                || !state.isCollisionShapeFullBlock(mc.level, p);
    }

    private static Map<BlockPos, BlockState> dependents(Minecraft mc, List<BlockPos> changed) {
        Set<BlockPos> inPlacement = new HashSet<>(changed);
        Map<BlockPos, BlockState> found = new LinkedHashMap<>();
        Predicate<BlockPos> add = p -> {
            if (found.size() >= NEARBY_LIMIT || inPlacement.contains(p) || found.containsKey(p)) return false;
            BlockState state = mc.level.getBlockState(p);
            if (!needsSupport(mc, p, state)) return false;
            found.put(p, state);
            return true;
        };
        for (BlockPos c : changed)
            for (Direction d : Direction.values()) {
                BlockPos first = c.relative(d);
                if (!add.test(first)) continue;
                for (Direction column : d.getAxis() == Direction.Axis.Y
                        ? new Direction[] {d}
                        : new Direction[] {Direction.UP, Direction.DOWN}) {
                    BlockPos p = first.relative(column);
                    for (int i = 1; i < CurveGen.MAX_COLUMN && add.test(p); i++) p = p.relative(column);
                }
            }
        return found;
    }

    private static boolean allowed(Minecraft mc, String doing) {
        if (canPlace(mc)) return true;
        say(Component.translatable(doing).withStyle(ChatFormatting.RED));
        return false;
    }

    public static void undo() {
        Minecraft mc = Minecraft.getInstance();
        if (!allowed(mc, "curvegen.placement.undo_permission")) return;
        Placed last = mc.level == null ? null : LAST.undo();
        if (last == null) {
            say(Component.translatable("curvegen.placement.nothing_undo"));
            return;
        }
        List<BlockPos> pos = new ArrayList<>(last.pos);
        List<BlockState> states = new ArrayList<>(last.old);
        last.nearby.forEach((p, state) -> {
            if (free(mc.level.getBlockState(p))) {
                pos.add(p);
                states.add(state);
            }
        });
        if (!last.cushions.isEmpty() && !CurveGenClient.platform.canSendToServer(PlaceCushionsPayload.ID))
            commandQueue.add(new Command(null, "kill @e[type=minecraft:cushion,tag=" + last.tag + "]"));
        send(pos, states, true, "undo");
    }

    public static void redo() {
        Minecraft mc = Minecraft.getInstance();
        if (!allowed(mc, "curvegen.placement.redo_permission")) return;
        Placed last = mc.level == null ? null : LAST.redo();
        if (last == null) {
            say(Component.translatable("curvegen.placement.nothing_redo"));
            return;
        }
        Map<BlockPos, BlockState> nearby = new LinkedHashMap<>(last.nearby);
        dependents(mc, last.pos).forEach(nearby::putIfAbsent);
        place(new Placed(last.pos, last.states, last.old, nearby, last.cushions, last.replace, newTag()), "redo");
    }

    private static void send(List<BlockPos> pos, List<BlockState> states, boolean undo, String doing) {
        if (pos.isEmpty()) return;
        if (CurveGenClient.platform.canSendToServer(PlaceBlocksPayload.ID)) {
            BlockPos origin = pos.get(0);
            int n = pos.size();
            for (int start = 0; start < n; start += PlaceBlocksPayload.MAX_PER_BATCH) {
                int end = Math.min(n, start + PlaceBlocksPayload.MAX_PER_BATCH);
                int[] off = new int[(end - start) * 3], st = new int[end - start];
                for (int i = start; i < end; i++) {
                    BlockPos p = pos.get(i);
                    off[3 * (i - start)] = p.getX() - origin.getX();
                    off[3 * (i - start) + 1] = p.getY() - origin.getY();
                    off[3 * (i - start) + 2] = p.getZ() - origin.getZ();
                    st[i - start] = Block.getId(states.get(i));
                }
                CurveGenClient.platform.sendToServer(new PlaceBlocksPayload(origin, off, st, end == n, n, undo));
            }
        } else {
            for (int i = 0; i < pos.size(); i++) {
                BlockPos p = pos.get(i);
                commandQueue.add(new Command(
                        p,
                        "setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " "
                                + BlockStateParser.serialize(states.get(i)) + (undo ? " strict" : "")));
            }
            int seconds = (int) Math.ceil(pos.size() / (COMMANDS_PER_TICK * 20.0));
            say(Component.translatable("curvegen.placement.fallback." + doing, pos.size(), seconds));
        }
    }

    private static final long SHOWN_MS = 2400, FADE_MS = 600;
    private static Component message;
    private static long messageAt;

    public static void say(Component t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        message = t;
        messageAt = Util.getMillis();
        mc.gui.hud.setOverlayMessage(Component.empty(), false);
        mc.getNarrator().saySystemQueued(t);
    }

    private static List<FormattedCharSequence> messageLines(GuiGraphicsExtractor dc, Font font) {
        List<FormattedCharSequence> lines = font.split(Component.literal(message.getString()), dc.guiWidth() - 24);
        return lines.size() > 3 ? lines.subList(0, 3) : lines;
    }

    public static int messageTop(GuiGraphicsExtractor dc) {
        int lines = message == null
                ? 1
                : Math.max(1, messageLines(dc, Minecraft.getInstance().font).size());
        return dc.guiHeight() - 66 - lines * 10;
    }

    public static void renderMessage(GuiGraphicsExtractor dc) {
        if (message == null) return;
        long age = Util.getMillis() - messageAt;
        if (age > SHOWN_MS + FADE_MS) {
            message = null;
            return;
        }
        float alpha = age <= SHOWN_MS ? 1 : 1 - (float) (age - SHOWN_MS) / FADE_MS;
        if (alpha <= 0.05f) return;
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = messageLines(dc, font);
        int w = 0;
        for (FormattedCharSequence line : lines) w = Math.max(w, font.width(line));
        TextColor own = message.getStyle().getColor();
        int colour = own != null ? own.getValue() : 0xFFFFFF;
        int h = lines.size() * 10 + 6, x = (dc.guiWidth() - w) / 2, y = dc.guiHeight() - 62 - lines.size() * 10;
        int a = Math.round(alpha * 255);
        dc.fill(x - 6, y - 4, x + w + 6, y - 4 + h, ARGB.color(Math.round(alpha * 0xC0), 0x101216));
        dc.outline(x - 6, y - 4, w + 12, h, ARGB.color(Math.round(alpha * 0x55), 0xFFFFFF));
        if (own != null) dc.fill(x - 6, y - 4, x - 4, y - 4 + h, ARGB.color(a, colour));
        for (int k = 0; k < lines.size(); k++)
            dc.text(font, lines.get(k), x + (w - font.width(lines.get(k))) / 2, y + k * 10, ARGB.color(a, colour));
    }
}
