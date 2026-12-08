package com.MechGaming.NoSoloPlay.server;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

import static java.util.concurrent.TimeUnit.SECONDS;

public final class AllowanceStoreTest {
    private static final long LIMIT = SECONDS.toNanos(60);

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]);
        Files.createDirectories(root);
        Path data = Files.createTempDirectory(root, "ledger-");
        AllowanceStore store = new AllowanceStore(data, ZoneId.of("America/New_York"), LocalTime.of(2, 30), LIMIT);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        // 02:30 falls in the spring gap. Java resolves it to 03:30 EDT this day.
        Instant beforeReset = Instant.parse("2026-03-08T07:29:40Z");
        AllowanceStore.Account player = store.load(first, beforeReset);
        expect(player.begin(beforeReset, 0), "first solo request");
        equal(55, store.load(first, beforeReset).remaining(), "crash recovery charges only the reserved time");
        equal(60, store.load(second, beforeReset).remaining(), "other UUID has its own allowance");

        // Bill elapsed time even if the next tick occurs seventeen seconds later.
        Instant stop = beforeReset.plusSeconds(17);
        player.charge(stop, SECONDS.toNanos(17), false);
        equal(43, store.load(first, stop).remaining(), "clean stop settles exact elapsed time");
        equal(43, store.load(first, beforeReset.plusSeconds(19)).remaining(), "no charge while disconnected");
        Instant afterReset = beforeReset.plusSeconds(20);
        equal(60, store.load(second, afterReset).remaining(), "reset at the shifted local time");

        player = store.load(first, stop);
        expect(player.begin(stop, 0), "resume before reset");
        expect(player.charge(stop.plusSeconds(10), SECONDS.toNanos(10), true), "continuous solo can cross reset");
        equal(53, player.remaining(), "only post-reset time carries into the new period");
        expect(!player.charge(stop.plusSeconds(70), SECONDS.toNanos(70), true), "exhaustion ends solo");
        equal(0, store.load(first, stop.plusSeconds(70)).remaining(), "exhaustion survives a restart");
        equal(0, store.load(first, beforeReset).remaining(), "a backward clock adjustment cannot grant another budget");
        equal(60, store.load(first, stop.plusSeconds(3 * 86400)).remaining(), "unused days do not accumulate");

        AllowanceStore autumn = new AllowanceStore(data.resolve("autumn"), ZoneId.of("America/New_York"),
            LocalTime.of(1, 30), LIMIT);
        Instant beforeOverlap = Instant.parse("2026-11-01T05:29:55Z");
        AllowanceStore.Account autumnPlayer = autumn.load(first, beforeOverlap);
        expect(autumnPlayer.begin(beforeOverlap, 0), "start before repeated time");
        autumnPlayer.charge(beforeOverlap.plusSeconds(2), SECONDS.toNanos(2), false);
        Instant firstReset = beforeOverlap.plusSeconds(5);
        autumnPlayer = autumn.load(first, firstReset);
        equal(60, autumnPlayer.remaining(), "reset during first occurrence in overlap");
        expect(autumnPlayer.begin(firstReset, 0), "start after first occurrence");
        autumnPlayer.charge(firstReset.plusSeconds(8), SECONDS.toNanos(8), false);
        equal(52, autumn.load(first, firstReset.plusSeconds(3600)).remaining(), "second occurrence does not reset twice");

        Path resizedPath = data.resolve("resized");
        AllowanceStore resized = new AllowanceStore(resizedPath, ZoneId.of("UTC"), LocalTime.MIDNIGHT, LIMIT);
        Instant today = Instant.parse("2026-12-08T12:00:00Z");
        UUID exhausted = UUID.randomUUID();
        UUID unspent = UUID.randomUUID();
        Instant later = today.plusSeconds(60);
        AllowanceStore.Account timed = spend(resized, first, today, 30);
        spend(resized, second, today, 45);
        spend(resized, exhausted, today, 60);
        resized.load(unspent, today);
        UUID legacy = UUID.randomUUID();
        ByteBuffer oldRecord = ByteBuffer.allocate(20);
        oldRecord.putInt(1).putLong(LocalDate.of(2026, 12, 8).toEpochDay()).putLong(SECONDS.toNanos(20));
        Files.write(resizedPath.resolve(legacy + ".dat"), oldRecord.array());
        resized.setLimit(SECONDS.toNanos(30));
        equal(30, timed.remaining(), "equal balances survive a lower maximum");
        equal(15, resized.load(second, later).remaining(), "lower balances survive a lower maximum");
        resized.setLimit(SECONDS.toNanos(120));
        equal(30, timed.remaining(), "raising the maximum preserves the connected balance");
        AllowanceStore restarted = new AllowanceStore(resizedPath, ZoneId.of("UTC"), LocalTime.MIDNIGHT, SECONDS.toNanos(120));
        equal(30, restarted.load(unspent, later).remaining(), "durable caps apply to offline, unused grants");
        equal(30, restarted.load(legacy, later).remaining(), "a legacy grant retains its balance and all caps");
        AllowanceStore.Account depleted = restarted.load(exhausted, later);
        equal(0, depleted.remaining(), "a higher maximum never revives an exhausted grant");
        depleted.refill(later, 0, false);
        equal(120, restarted.load(exhausted, later).remaining(), "refill survives restart without starting solo");
        timed = restarted.load(second, later);
        expect(timed.begin(later, 0), "start with a partial balance");
        timed.refill(later.plusSeconds(3), SECONDS.toNanos(3), true);
        equal(120, timed.remaining(), "active refill restores the full balance");
        equal(115, restarted.load(second, later).remaining(), "active refill reserves time against crashes");
        timed.charge(later.plusSeconds(7), SECONDS.toNanos(7), false);
        equal(116, restarted.load(second, later).remaining(), "charging continues from the live refill");
        equal(120, restarted.load(first, today.plusSeconds(86400)).remaining(), "the next day grants the new maximum");
        equal(120, restarted.load(UUID.randomUUID(), later).remaining(), "new players receive the current maximum");
        AllowanceStore editedConfig = new AllowanceStore(resizedPath, ZoneId.of("UTC"), LocalTime.MIDNIGHT, SECONDS.toNanos(20));
        equal(20, editedConfig.load(exhausted, later).remaining(), "config edits also cap an offline balance");

        System.out.println("Allowance persistence, elapsed time, resets, limit changes, and refill checks passed.");
    }

    private static AllowanceStore.Account spend(AllowanceStore store, UUID player, Instant start, long seconds) throws Exception {
        AllowanceStore.Account timed = store.load(player, start);
        expect(timed.begin(start, 0), "start before updating the limit");
        timed.charge(start.plusSeconds(seconds), SECONDS.toNanos(seconds), false);
        return timed;
    }

    private static void equal(long expectedSeconds, long actual, String description) {
        expect(actual == SECONDS.toNanos(expectedSeconds), description + " (expected " + expectedSeconds
            + " seconds, got " + actual + " nanoseconds)");
    }

    private static void expect(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }
}
