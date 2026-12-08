package com.MechGaming.NoSoloPlay.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;
import static java.util.concurrent.TimeUnit.SECONDS;

final class AllowanceStore {
    private static final int FORMAT = 2;
    private static final long MAX_LIMIT = Duration.ofDays(1).toNanos();
    private static final long LEASE = SECONDS.toNanos(5);
    private static final long RENEW_MARGIN = SECONDS.toNanos(1);
    private final Path directory;
    private final ZoneId zone;
    private final LocalTime reset;
    private final long configuredLimit;
    private List<Long> limits;

    AllowanceStore(Path directory, ZoneId zone, LocalTime reset, long limit) {
        this.directory = directory;
        this.zone = zone;
        this.reset = reset;
        configuredLimit = limit;
    }

    void setLimit(long nanos) throws IOException {
        loadLimits();
        if (limit() != nanos) {
            List<Long> updated = new ArrayList<>(limits);
            updated.add(nanos);
            writeLimits(updated);
        }
    }

    private void loadLimits() throws IOException {
        if (limits != null) {
            return;
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(directory.resolve("limits.dat"));
        } catch (NoSuchFileException absent) {
            writeLimits(java.util.Collections.singletonList(configuredLimit));
            return;
        }
        if (bytes.length < Long.BYTES || bytes.length % Long.BYTES != 0) {
            throw new IOException("Invalid solo allowance limit history");
        }
        ByteBuffer record = ByteBuffer.wrap(bytes);
        List<Long> saved = new ArrayList<>();
        while (record.hasRemaining()) {
            long maximum = record.getLong();
            if (!validBalance(maximum)) {
                throw new IOException("Invalid maximum in solo allowance limit history");
            }
            saved.add(maximum);
        }
        if (saved.get(saved.size() - 1) != configuredLimit) {
            saved.add(configuredLimit);
            writeLimits(saved);
        } else {
            limits = saved;
        }
    }

    private void writeLimits(List<Long> updated) throws IOException {
        ByteBuffer record = ByteBuffer.allocate(updated.size() * Long.BYTES);
        for (long maximum : updated) {
            record.putLong(maximum);
        }
        record.flip();
        writeRecord(directory.resolve("limits.dat"), record);
        limits = updated;
    }

    private long limit() {
        return limits.get(limits.size() - 1);
    }

    private static boolean validBalance(long balance) {
        return balance >= 0 && balance <= MAX_LIMIT;
    }

    Account load(UUID id, Instant now) throws IOException {
        loadLimits();
        LocalDate day = dayAt(now);
        Path file = directory.resolve(id + ".dat");
        byte[] data;
        try {
            data = Files.readAllBytes(file);
        } catch (NoSuchFileException absent) {
            return newAccount(file, day);
        }
        int legacySize = Integer.BYTES + 2 * Long.BYTES;
        if (data.length != legacySize && data.length != legacySize + Integer.BYTES) {
            throw new IOException("Invalid allowance record size for " + id);
        }
        ByteBuffer record = ByteBuffer.wrap(data);
        int version = record.getInt();
        long epochDay = record.getLong();
        long value = record.getLong();
        boolean legacy = version == 1 && data.length == legacySize;
        boolean current = version == FORMAT && data.length == legacySize + Integer.BYTES;
        int revision = current ? record.getInt() : 0;
        if ((!legacy && !current) || epochDay < LocalDate.MIN.toEpochDay() || epochDay > LocalDate.MAX.toEpochDay()
                || !validBalance(value) || revision < 0 || revision >= limits.size()) {
            throw new IOException("Invalid allowance record for " + id);
        }
        LocalDate savedDay = LocalDate.ofEpochDay(epochDay);
        if (day.isAfter(savedDay)) {
            return newAccount(file, day);
        }
        // Older records stored time used rather than the balance.
        long remaining = legacy ? Math.max(0, limits.get(0) - value) : value;
        Account account = new Account(file, savedDay, remaining, revision);
        account.reconcileLimits();
        if (legacy || account.revision != revision) {
            account.write(account.remaining);
        }
        return account;
    }

    private Account newAccount(Path file, LocalDate day) throws IOException {
        Account account = new Account(file, day, limit(), limits.size() - 1);
        account.write(account.remaining);
        return account;
    }

    private LocalDate dayAt(Instant now) {
        LocalDate localDay = now.atZone(zone).toLocalDate();
        return now.isBefore(boundary(localDay)) ? localDay.minusDays(1) : localDay;
    }

    private Instant boundary(LocalDate day) {
        return day.atTime(reset).atZone(zone).toInstant();
    }

    final class Account {
        private final Path file;
        private LocalDate day;
        private long remaining;
        private long persisted = -1;
        private int revision;
        private long lastNanos;

        private Account(Path file, LocalDate day, long remaining, int revision) {
            this.file = file;
            this.day = day;
            this.remaining = remaining;
            this.revision = revision;
        }

        LocalDate period() {
            return day;
        }

        long remaining(Instant now) throws IOException {
            reconcileLimits();
            if (rollTo(dayAt(now))) {
                write(remaining);
            }
            return remaining;
        }

        long remaining() {
            reconcileLimits();
            return remaining;
        }

        boolean begin(Instant now, long nanoTime) throws IOException {
            if (remaining(now) == 0) {
                return false;
            }
            reserve();
            lastNanos = nanoTime;
            return true;
        }

        void refill(Instant now, long nanoTime, boolean playing) throws IOException {
            remaining(now);
            long maximum = limit();
            // A live refill still reserves the next short interval against a crash.
            write(playing ? Math.max(0, maximum - LEASE) : maximum);
            remaining = maximum;
            lastNanos = nanoTime;
        }

        boolean charge(Instant now, long nanoTime, boolean continuing) throws IOException {
            reconcileLimits();
            long elapsed = Math.max(0, nanoTime - lastNanos);
            lastNanos = nanoTime;
            LocalDate today = dayAt(now);
            boolean expiredBeforeReset = false;
            if (today.isAfter(day)) {
                long afterReset = Math.min(elapsed, Duration.between(boundary(today), now).toNanos());
                long beforeReset = elapsed - afterReset;
                expiredBeforeReset = beforeReset >= remaining();
                rollTo(today);
                elapsed = expiredBeforeReset ? 0 : afterReset;
            }
            remaining -= Math.min(elapsed, remaining);
            if (!continuing || remaining == 0 || expiredBeforeReset) {
                write(remaining);
                return false;
            }
            if (remaining - persisted <= RENEW_MARGIN || persisted < 0) {
                reserve();
            }
            return true;
        }

        private void reconcileLimits() {
            // Replay every cap because a later increase cannot undo an earlier decrease.
            while (revision < limits.size() - 1) {
                remaining = Math.min(remaining, limits.get(++revision));
                persisted = -1;
            }
        }

        private boolean rollTo(LocalDate today) {
            // Keep the ledger on the latest observed day if the system clock moves backward.
            if (today.isAfter(day)) {
                day = today;
                remaining = limit();
                revision = limits.size() - 1;
                persisted = -1;
                return true;
            }
            return false;
        }

        private void reserve() throws IOException {
            // Persist a short reservation before granting gameplay. A clean stop settles actual use.
            write(Math.max(0, remaining - LEASE));
        }

        private void write(long nanos) throws IOException {
            if (nanos == persisted) {
                return;
            }
            ByteBuffer record = ByteBuffer.allocate(2 * Integer.BYTES + 2 * Long.BYTES);
            record.putInt(FORMAT).putLong(day.toEpochDay()).putLong(nanos).putInt(revision).flip();
            writeRecord(file, record);
            persisted = nanos;
        }
    }

    private void writeRecord(Path file, ByteBuffer record) throws IOException {
        Files.createDirectories(directory);
        Path pending = file.resolveSibling(file.getFileName() + ".tmp");
        try (FileChannel output = FileChannel.open(pending, CREATE, TRUNCATE_EXISTING, WRITE)) {
            while (record.hasRemaining()) {
                output.write(record);
            }
            output.force(true);
        }
        Files.move(pending, file, ATOMIC_MOVE, REPLACE_EXISTING);
    }
}
