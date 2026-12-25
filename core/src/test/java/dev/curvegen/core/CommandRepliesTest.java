package dev.curvegen.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class CommandRepliesTest {
    private static final String NO_COMMAND = "command.unknown.command", S = CommandReplies.SUCCESS;

    @Test
    void nothingIsHiddenUntilTheModSendsCommands() {
        CommandReplies r = new CommandReplies();
        assertFalse(r.hidesSuccess(S, 1, 2, 3));
        assertFalse(r.hidesFailure(CommandReplies.FAILED));
        assertFalse(r.hidesFailure(NO_COMMAND));
        assertFalse(r.hidesFailure(CommandReplies.HERE));
    }

    @Test
    void itsOwnRepliesAreHiddenAndNoMore() {
        CommandReplies r = new CommandReplies();
        r.sent(1, 2, 3);
        r.sent(1, 2, 4);
        r.sent(1, 2, 5);
        assertFalse(r.hidesSuccess(S, 9, 9, 9), "the player's own /setblock somewhere else");
        assertFalse(r.hidesSuccess("commands.time.query", 1, 2, 3), "another command's result");
        assertFalse(r.hidesFailure("commands.fill.failed"), "an error /setblock can't give");
        assertFalse(r.hidesFailure("commands.time.query"));
        assertFalse(r.hidesFailure(null));
        assertEquals(3, r.awaiting(), "none of those used up a reply");
        assertTrue(r.hidesSuccess(S, 1, 2, 3));
        assertFalse(r.hidesSuccess(S, 1, 2, 3), "only one command went there");
        assertTrue(r.hidesFailure(CommandReplies.FAILED), "the block was already there");
        assertEquals(1, r.awaiting());
        assertTrue(r.hidesSuccess(S, 1, 2, 5));
        assertEquals(0, r.awaiting());
        assertFalse(r.hidesFailure(CommandReplies.FAILED), "every command has been answered");
        assertFalse(r.hidesSuccess(S, 1, 2, 4));
    }

    @Test
    void cushionRepliesAreHiddenInTurn() {
        String summoned = "commands.summon.success", killed = "commands.kill.success.multiple";
        CommandReplies r = new CommandReplies();
        assertFalse(r.hidesSuccess(summoned));
        r.sent("summon minecraft:cushion 1.5 2.0 3.5");
        r.other("summon pig");
        r.sent("summon minecraft:cushion 2.5 2.0 3.5");
        r.sent("kill @e[tag=a]");
        assertFalse(r.hidesSuccess("commands.give.success.single"));
        assertTrue(r.hidesSuccess(summoned));
        assertFalse(r.hidesSuccess(summoned), "the player's own pig");
        assertTrue(r.hidesSuccess(summoned));
        assertTrue(r.hidesSuccess(killed));
        assertEquals(0, r.awaiting());
        assertFalse(r.hidesSuccess(killed));

        r.sent("kill @e[tag=a]");
        assertTrue(r.hidesFailure(CommandReplies.NOTHING_TO_KILL), "the cushions were already gone");
        r.sent(1, 2, 3);
        assertFalse(r.hidesFailure(CommandReplies.NOTHING_TO_KILL), "the player's own command");
        assertTrue(r.hidesSuccess(CommandReplies.SUCCESS, 1, 2, 3));
        r.sent("summon minecraft:cushion 1.5 2.0 3.5");
        r.sent("summon minecraft:cushion 1.5 2.0 3.5");
        assertFalse(r.hidesFailure("argument.resource.not_found"), "the first reason shows");
        assertTrue(r.hidesFailure("argument.resource.not_found"));
        assertEquals(0, r.awaiting());
    }

    @Test
    void anUnclearSummonShowsWhatFollows() {
        CommandReplies r = new CommandReplies();
        r.sent("summon minecraft:cushion 1.5 2.0 3.5");
        r.other("execute as @a run summon pig");
        assertTrue(r.hidesSuccess("commands.summon.success"));
        assertFalse(r.hidesSuccess("commands.summon.success"));
        assertFalse(r.hidesSuccess("commands.summon.success"));
    }

    @Test
    void theSamePositionTwiceHidesTwoReplies() {
        CommandReplies r = new CommandReplies();
        r.sent(1, 2, 3);
        r.sent(1, 2, 3);
        assertTrue(r.hidesSuccess(S, 1, 2, 3));
        assertTrue(r.hidesSuccess(S, 1, 2, 3));
        assertFalse(r.hidesSuccess(S, 1, 2, 3));
    }

    @Test
    void thePlayersOwnFailuresShowInTheirPlaceInTheOrder() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        r.other("setblock 9 9 9 stone");
        r.sent(1, 0, 0);
        r.sent(2, 0, 0);
        r.other("fill 5000 0 0 5000 0 0 stone");
        r.other("fill 5000 0 0 5000 0 0 stone");
        r.sent(3, 0, 0);
        assertTrue(r.hidesSuccess(S, 0, 0, 0));
        assertFalse(r.hidesFailure(CommandReplies.FAILED), "the player's");
        assertTrue(r.hidesSuccess(S, 1, 0, 0), "the mod's next reply isn't let through by it");
        assertTrue(r.hidesFailure(CommandReplies.FAILED), "the mod's own");
        assertFalse(r.hidesFailure("argument.pos.unloaded"));
        assertFalse(r.hidesFailure("argument.pos.unloaded"), "the same error again is still the player's");
        assertTrue(r.hidesSuccess(S, 3, 0, 0));
        assertEquals(0, r.awaiting());
    }

    @Test
    void aPlayersCommandThatPrintsNoErrorIsPassedByTheNextSuccess() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        r.other("time query daytime");
        r.sent(1, 0, 0);
        r.sent(2, 0, 0);
        assertTrue(r.hidesSuccess(S, 0, 0, 0));
        assertTrue(r.hidesSuccess(S, 1, 0, 0));
        assertTrue(r.hidesFailure(CommandReplies.FAILED));
        assertEquals(0, r.awaiting());
    }

    @Test
    void aPlayersCommandBetweenTwoBatchesKeepsItsPlace() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        assertTrue(r.hidesSuccess(S, 0, 0, 0));
        r.other("setblock 9 9 9 stone");
        r.sent(1, 0, 0);
        r.sent(2, 0, 0);
        assertFalse(r.hidesFailure(CommandReplies.FAILED), "the player's");
        assertTrue(r.hidesSuccess(S, 1, 0, 0));
        assertTrue(r.hidesSuccess(S, 2, 0, 0));
    }

    @Test
    void aSyntaxErrorsSecondLineGoesWithItsFirst() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        r.sent(1, 0, 0);
        r.other("setblock 9 9 9 nonsense");
        r.sent(2, 0, 0);
        assertFalse(r.hidesFailure("argument.block.id.invalid"), "the mod's first");
        assertFalse(r.hidesFailure(CommandReplies.HERE));
        assertTrue(r.hidesFailure("argument.block.id.invalid"));
        assertTrue(r.hidesFailure(CommandReplies.HERE));
        assertFalse(r.hidesFailure("argument.block.id.invalid"), "the player's");
        assertFalse(r.hidesFailure(CommandReplies.HERE), "and so is its second line");
        assertFalse(r.hidesFailure("argument.block.id.invalid"));
        assertFalse(r.hidesFailure(CommandReplies.HERE));
    }

    @Test
    void thePlayersOwnSuccessAtABlockTheModIsSettingShows() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        r.other("setblock 1 0 0 minecraft:stone");
        r.sent(1, 0, 0);
        r.sent(2, 0, 0);
        assertTrue(r.hidesSuccess(S, 0, 0, 0));
        assertFalse(r.hidesSuccess(S, 1, 0, 0), "the player got there first");
        assertTrue(r.hidesFailure(CommandReplies.FAILED), "so the mod's had nothing to change");
        assertTrue(r.hidesSuccess(S, 2, 0, 0));
    }

    @Test
    void aPlayersSetblockAtAnUnknownPlaceMayBeTheOneThatWorked() {
        CommandReplies r = new CommandReplies();
        r.sent(5, 0, 0);
        r.other("setblock ~ ~ ~ stone");
        r.sent(6, 0, 0);
        r.sent(7, 0, 0);
        assertTrue(r.hidesSuccess(S, 5, 0, 0));
        assertFalse(r.hidesSuccess(S, 6, 0, 0), "it may be the player's, so it shows");
        assertTrue(r.hidesFailure(CommandReplies.FAILED), "the mod's, which found the block already there");
        assertTrue(r.hidesSuccess(S, 7, 0, 0));
        r.sent(8, 0, 0);
        r.other("execute as @a run setblock ~ ~1 ~ stone");
        assertTrue(r.hidesSuccess(S, 8, 0, 0), "sent before the player's");
        assertFalse(r.hidesSuccess(S, 1, 1, 1));
    }

    @Test
    void aNestedSetblockCanPrintMoreThanOneReply() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        r.other("execute as @a run execute at @s run setblock ~ ~ ~ stone");
        r.sent(1, 0, 0);
        assertTrue(r.hidesSuccess(S, 0, 0, 0));
        assertFalse(r.hidesSuccess(S, 5, 0, 0));
        for (int t = 0; t < CommandReplies.TIMEOUT; t++) r.tick();
        assertFalse(r.hidesSuccess(S, 1, 0, 0));
        assertFalse(r.hidesFailure(CommandReplies.FAILED));
        r.sent(2, 0, 0);
        assertFalse(r.hidesSuccess(S, 2, 0, 0));
        for (int t = 0; t <= CommandReplies.TIMEOUT; t++) r.tick();
        r.sent(3, 0, 0);
        assertTrue(r.hidesSuccess(S, 3, 0, 0));
    }

    @Test
    void textInAnotherCommandIsNotANestedSetblock() {
        CommandReplies r = new CommandReplies();
        r.other("execute run say run setblock 1 0 0 stone");
        r.sent(1, 0, 0);
        r.sent(2, 0, 0);
        assertTrue(r.hidesSuccess(S, 1, 0, 0));
        assertTrue(r.hidesSuccess(S, 2, 0, 0));
    }

    @Test
    void anErrorAfterAPlayersQuietCommandShowsAndSoDoTheNext() {
        CommandReplies r = new CommandReplies();
        r.other("time query daytime");
        r.sent(0, 0, 0);
        r.other("setblock 9 9 9 stone");
        r.sent(1, 0, 0);
        r.sent(2, 0, 0);
        r.sent(3, 0, 0);
        assertFalse(r.hidesFailure(CommandReplies.FAILED), "the mod's, taken for the reply to the first command");
        assertFalse(r.hidesFailure(CommandReplies.FAILED), "the player's, which mustn't be hidden");
        assertFalse(r.hidesFailure(CommandReplies.FAILED), "still unsure whose");
        assertTrue(r.hidesSuccess(S, 2, 0, 0), "a success says where the replies have got to");
        assertTrue(r.hidesFailure(CommandReplies.FAILED));
        assertEquals(0, r.awaiting());
    }

    @Test
    void thePlayersCommandsAloneHideNothing() {
        CommandReplies r = new CommandReplies();
        r.other("setblock 1 2 3 stone");
        r.other("setblock 1 2 3 stone");
        assertFalse(r.hidesSuccess(S, 1, 2, 3));
        assertFalse(r.hidesFailure(CommandReplies.FAILED));
        assertFalse(r.hidesFailure(CommandReplies.HERE));
    }

    @Test
    void aSuccessAnswersTheCommandsBeforeItToo() {
        CommandReplies r = new CommandReplies();
        for (int k = 0; k < 3; k++) r.sent(k, 0, 0);
        assertTrue(r.hidesSuccess(S, 1, 0, 0), "the first one's reply never came");
        assertEquals(1, r.awaiting());
        assertFalse(r.hidesSuccess(S, 0, 0, 0));
    }

    @Test
    void anErrorThePlayerNeedsShowsOnce() {
        CommandReplies r = new CommandReplies();
        for (int k = 0; k < 3; k++) r.sent(k, 0, 0);
        assertFalse(r.hidesFailure(NO_COMMAND));
        assertFalse(r.hidesFailure(CommandReplies.HERE));
        for (int k = 1; k < 3; k++) {
            assertTrue(r.hidesFailure(NO_COMMAND));
            assertTrue(r.hidesFailure(CommandReplies.HERE), "also after the last command's error");
        }
        assertEquals(0, r.awaiting());
        assertFalse(r.hidesFailure(NO_COMMAND), "the player's own mistake afterwards");
        r.sent(0, 0, 0);
        r.sent(0, 0, 1);
        assertTrue(r.hidesFailure(NO_COMMAND), "still the same run of commands");
        assertFalse(r.hidesFailure("argument.pos.unloaded"));
    }

    @Test
    void theNextRunShowsItsErrorAgain() {
        CommandReplies r = new CommandReplies();
        r.sent(0, 0, 0);
        assertFalse(r.hidesFailure(NO_COMMAND));
        for (int t = 0; t <= CommandReplies.GRACE; t++) r.tick();
        assertFalse(r.hidesFailure(CommandReplies.HERE), "too late to belong to the mod's command");
        r.sent(0, 0, 0);
        assertFalse(r.hidesFailure(NO_COMMAND));
    }

    @Test
    void repliesThatNeverComeAreGivenUpOn() {
        CommandReplies r = new CommandReplies();
        r.sent(1, 2, 3);
        r.sent(1, 2, 4);
        for (int t = 0; t < CommandReplies.TIMEOUT; t++) r.tick();
        assertTrue(r.hidesSuccess(S, 1, 2, 3), "a reply restarts the wait");
        for (int t = 0; t <= CommandReplies.TIMEOUT; t++) r.tick();
        assertEquals(0, r.awaiting());
        assertFalse(r.hidesSuccess(S, 1, 2, 4));
    }
}
