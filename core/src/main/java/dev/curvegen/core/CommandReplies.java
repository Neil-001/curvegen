package dev.curvegen.core;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class CommandReplies {
    public static final String SUCCESS = "commands.setblock.success",
            FAILED = "commands.setblock.failed",
            HERE = "command.context.here",
            NOTHING_TO_KILL = "argument.entity.notfound.entity";
    private static final String SUMMONED = "commands.summon.success", KILLED = "commands.kill.success";
    private static final String[] ERRORS = {
        "command.unknown.",
        "argument.pos.",
        "argument.block.",
        "argument.id.",
        "argument.resource.",
        "commands.summon.failed",
        "commands.summon.invalidPosition"
    };
    private static final Pattern SETBLOCK = Pattern.compile("setblock (-?\\d+) (-?\\d+) (-?\\d+)( .*)?");
    private static final Pattern NESTED_COMMAND = Pattern.compile("^(?:execute|return)\\s+(?:run|.*?\\s+run)\\s+");
    static final int TIMEOUT = 200, GRACE = 40;

    private record Pos(int x, int y, int z) {}

    private record Sent(
            @Nullable Pos pos,
            boolean own,
            boolean anywhere,
            @Nullable String success) {
        boolean sets(Pos p) {
            return anywhere || p.equals(pos);
        }

        boolean reports(String key) {
            return this == MULTIPLE_REPLIES
                    ? key.startsWith(SUMMONED) || key.startsWith(KILLED)
                    : success != null && key.startsWith(success);
        }
    }

    private static final Sent MULTIPLE_REPLIES = new Sent(null, false, true, null);
    private final ArrayDeque<Sent> sent = new ArrayDeque<>();
    private final Set<String> shown = new HashSet<>();
    private int own;
    private boolean ownError;
    private boolean unsure;
    private int idle, grace;

    public void sent(int x, int y, int z) {
        sent(new Sent(new Pos(x, y, z), true, false, null));
    }

    public void sent(String command) {
        sent(new Sent(null, true, false, successOf(command)));
    }

    private void sent(Sent command) {
        idle = 0;
        if (sent.peekLast() == MULTIPLE_REPLIES) return;
        if (own == 0 && grace == 0) shown.clear();
        sent.add(command);
        own++;
    }

    private static @Nullable String successOf(String command) {
        return command.startsWith("summon ") ? SUMMONED : command.startsWith("kill ") ? KILLED : null;
    }

    public void other(String command) {
        idle = 0;
        if (sent.peekLast() == MULTIPLE_REPLIES) return;
        String executable = command;
        Matcher nested = NESTED_COMMAND.matcher(executable);
        while (nested.lookingAt()) {
            executable = executable.substring(nested.end());
            nested.reset(executable);
        }
        boolean setblock = executable.equals("setblock") || executable.startsWith("setblock ");
        if ((setblock || successOf(executable) != null) && !executable.equals(command)) {
            sent.add(MULTIPLE_REPLIES);
            return;
        }
        Pos pos = setblockAt(command);
        sent.add(new Sent(pos, false, pos == null && setblock, successOf(command)));
    }

    private static @Nullable Pos setblockAt(String command) {
        Matcher m = SETBLOCK.matcher(command);
        if (!m.matches()) return null;
        try {
            return new Pos(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        } catch (NumberFormatException _) {
            return null;
        }
    }

    public void tick() {
        if (!sent.isEmpty() && ++idle > TIMEOUT) {
            sent.clear();
            own = 0;
            unsure = false;
        }
        if (own == 0 && grace > 0 && --grace == 0) ownError = false;
    }

    public int awaiting() {
        return own;
    }

    public boolean hidesSuccess(String key, int x, int y, int z) {
        Pos p = new Pos(x, y, z);
        return SUCCESS.equals(key) && answers(c -> c.sets(p));
    }

    public boolean hidesSuccess(String key) {
        return answers(c -> c.reports(key));
    }

    private boolean answers(Predicate<Sent> reply) {
        if (sent.stream().noneMatch(reply)) return false;
        ownError = false;
        while (!reply.test(sent.peek())) remove();
        if (sent.peek() == MULTIPLE_REPLIES) {
            idle = 0;
            return false;
        }
        Sent answered = remove();
        if (answered.own) unsure = false;
        return answered.own;
    }

    public boolean hidesFailure(String key) {
        if (key == null) return false;
        if (key.equals(HERE)) return ownError && !shown.add(key);
        ownError = false;
        if (sent.isEmpty()) return false;
        if (sent.peek() == MULTIPLE_REPLIES) {
            idle = 0;
            return false;
        }
        if (!sent.peek().own) {
            remove();
            unsure = !sent.isEmpty();
            return false;
        }
        boolean harmless = key.equals(FAILED) || key.equals(NOTHING_TO_KILL) && KILLED.equals(sent.peek().success);
        if (!harmless && !isError(key)) return false;
        remove();
        if (unsure) {
            unsure = !sent.isEmpty();
            return false;
        }
        ownError = true;
        return harmless || !shown.add(key);
    }

    private static boolean isError(String key) {
        for (String start : ERRORS) if (key.startsWith(start)) return true;
        return false;
    }

    private Sent remove() {
        Sent c = sent.remove();
        idle = 0;
        if (c.own && --own == 0) grace = GRACE;
        return c;
    }
}
