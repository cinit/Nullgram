package org.telegram.tgnet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.telegram.tgnet.tl.TL_update;

public class BotReactionUpdateTest {
    private static void vector(SerializedData data, int count) {
        data.writeInt32(Vector.constructor);
        data.writeInt32(count);
    }

    // Build the wire format independently of the bot update serializers.
    private static void writeReactionChange(SerializedData data, boolean removed) {
        data.writeInt32(0xac21d3ce);
        data.writeInt32(TLRPC.TL_peerChannel.constructor);
        data.writeInt64(12345678901L);
        data.writeInt32(42);
        data.writeInt32(1700000000);
        data.writeInt32(TLRPC.TL_peerUser.constructor);
        data.writeInt64(6789012345L);
        vector(data, 1);
        data.writeInt32(TLRPC.TL_reactionCustomEmoji.constructor);
        data.writeInt64(111);
        vector(data, removed ? 0 : 1);
        if (!removed) {
            data.writeInt32(TLRPC.TL_reactionCustomEmoji.constructor);
            data.writeInt64(222);
        }
        data.writeInt32(81);
    }

    private static TLRPC.Updates parseUpdates(SerializedData data) {
        SerializedData input = new SerializedData(data.toByteArray());
        input.setDataSourceType(TLDataSourceType.NETWORK);
        TLRPC.Updates updates = TLRPC.Updates.TLdeserialize(input, input.readInt32(true), true);
        assertEquals(0, input.remaining());
        SerializedData output = new SerializedData();
        updates.serializeToStream(output);
        assertArrayEquals(data.toByteArray(), output.toByteArray());
        return updates;
    }

    @Test
    public void publicAndAnonymousReactionsPreserveFollowingUpdates() {
        SerializedData data = new SerializedData();
        data.writeInt32(TLRPC.TL_updates.constructor);
        vector(data, 3);
        writeReactionChange(data, false);
        data.writeInt32(0x09cb7759);
        data.writeInt32(TLRPC.TL_peerChannel.constructor);
        data.writeInt64(9876543210L);
        data.writeInt32(123);
        data.writeInt32(1700000001);
        vector(data, 1);
        data.writeInt32(TLRPC.TL_reactionCount.constructor);
        data.writeInt32(0); // flags
        data.writeInt32(TLRPC.TL_reactionCustomEmoji.constructor);
        data.writeInt64(333);
        data.writeInt32(7);
        data.writeInt32(82);
        data.writeInt32(TL_update.TL_updateMessageID.constructor);
        data.writeInt32(124);
        data.writeInt64(456);
        vector(data, 0); // users
        vector(data, 0); // chats
        data.writeInt32(1700000002);
        data.writeInt32(9);

        TLRPC.Updates batch = parseUpdates(data);
        assertEquals(3, batch.updates.size());
        TL_update.TL_updateBotMessageReaction change = (TL_update.TL_updateBotMessageReaction) batch.updates.get(0);
        assertEquals(12345678901L, change.peer.channel_id);
        assertEquals(42, change.msg_id);
        assertEquals(1700000000, change.date);
        assertEquals(6789012345L, change.actor.user_id);
        assertEquals(111, ((TLRPC.TL_reactionCustomEmoji) change.old_reactions.get(0)).document_id);
        assertEquals(222, ((TLRPC.TL_reactionCustomEmoji) change.new_reactions.get(0)).document_id);
        assertEquals(81, change.qts);
        TL_update.TL_updateBotMessageReactions counts = (TL_update.TL_updateBotMessageReactions) batch.updates.get(1);
        assertEquals(9876543210L, counts.peer.channel_id);
        assertEquals(123, counts.msg_id);
        assertEquals(1700000001, counts.date);
        assertEquals(7, counts.reactions.get(0).count);
        assertEquals(333, ((TLRPC.TL_reactionCustomEmoji) counts.reactions.get(0).reaction).document_id);
        assertEquals(82, counts.qts);
        assertEquals(124, ((TL_update.TL_updateMessageID) batch.updates.get(2)).id);
        assertEquals(9, batch.seq);
    }

    @Test
    public void shortUpdateCanRemoveTheLastReaction() {
        SerializedData data = new SerializedData();
        data.writeInt32(TLRPC.TL_updateShort.constructor);
        writeReactionChange(data, true);
        data.writeInt32(1700000003);

        TLRPC.Updates shortUpdate = parseUpdates(data);
        TL_update.TL_updateBotMessageReaction change = (TL_update.TL_updateBotMessageReaction) shortUpdate.update;
        assertTrue(change.new_reactions.isEmpty());
        assertEquals(81, change.qts);
        assertEquals(1700000003, shortUpdate.date);
    }

    @Test
    public void differenceKeepsBotEventsSeparateFromRegularReactions() {
        TLRPC.TL_updates_difference difference = new TLRPC.TL_updates_difference();
        TL_update.TL_updateBotMessageReactions counts = new TL_update.TL_updateBotMessageReactions();
        counts.peer = new TLRPC.TL_peerChannel();
        counts.qts = 83;
        difference.other_updates.add(counts);
        TL_update.TL_updateMessageReactions regular = new TL_update.TL_updateMessageReactions();
        regular.peer = counts.peer;
        regular.reactions = new TLRPC.TL_messageReactions();
        difference.other_updates.add(regular);
        difference.state = new TLRPC.TL_updates_state();
        difference.state.qts = 83;

        SerializedData output = new SerializedData();
        difference.serializeToStream(output);
        SerializedData input = new SerializedData(output.toByteArray());
        TLRPC.updates_Difference parsed = TLRPC.updates_Difference.TLdeserialize(input, input.readInt32(true), true);
        assertEquals(0, input.remaining());
        assertEquals(83, ((TL_update.BotQtsUpdate) parsed.other_updates.get(0)).qts);
        assertTrue(parsed.other_updates.get(1) instanceof TL_update.TL_updateMessageReactions);
        assertEquals(83, parsed.state.qts);
    }
}
