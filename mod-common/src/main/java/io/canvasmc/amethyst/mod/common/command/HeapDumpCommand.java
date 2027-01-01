package io.canvasmc.amethyst.mod.common.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.sun.management.HotSpotDiagnosticMXBean;
import io.canvasmc.amethyst.AmethystUtils;
import io.canvasmc.amethyst.PlatformImplementation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import static io.canvasmc.amethyst.mod.common.command.Feedback.DIM;
import static io.canvasmc.amethyst.mod.common.command.Feedback.ELLIPSIS;
import static io.canvasmc.amethyst.mod.common.command.Feedback.GOOD;
import static io.canvasmc.amethyst.mod.common.command.Feedback.INFORMATION;
import static io.canvasmc.amethyst.mod.common.command.Feedback.PRIMARY;
import static io.canvasmc.amethyst.mod.common.command.Feedback.SECONDARY;
import static io.canvasmc.amethyst.mod.common.command.Feedback.hover;
import static io.canvasmc.amethyst.mod.common.command.Feedback.line;
import static io.canvasmc.amethyst.mod.common.command.Feedback.millis;
import static io.canvasmc.amethyst.mod.common.command.Feedback.size;
import static io.canvasmc.amethyst.mod.common.command.Feedback.sub;
import static io.canvasmc.amethyst.mod.common.command.Feedback.text;

public final class HeapDumpCommand implements Subcommand {

    private static final String GC = "--gc";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyMMdd-HHmmss", Locale.ROOT);
    private static final AtomicBoolean DUMPING = new AtomicBoolean();

    @Override
    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("heapdump")
            .executes((context) -> dump(context.getSource(), false))
            .then(Commands.literal(GC).executes((context) -> dump(context.getSource(), true)))
            .build();
    }

    private static int dump(final CommandSourceStack source, final boolean gc) throws CommandSyntaxException {
        final HotSpotDiagnosticMXBean bean = Memory.hotSpot();
        if (bean == null) {
            throw Feedback.fail("This JVM can't write heap dumps, it needs to be HotSpot based");
        }

        if (!DUMPING.compareAndSet(false, true)) {
            throw Feedback.fail("A heap dump is being written already");
        }

        final Path file = PlatformImplementation.get().reports()
            .resolve("heapdumps")
            .resolve("heap-" + LocalDateTime.now().format(STAMP) + ".hprof")
            .toAbsolutePath();

        Feedback.reply(
            source,
            Feedback.lines(List.of(
                line(false, text(gc ? "Collecting, then dumping the heap" : "Dumping the heap", PRIMARY))
                    .append(text(ELLIPSIS, DIM)),
                sub(text("The server pauses until it's written, this can take a while on big heaps", DIM))
            )),
            true
        );

        Thread.ofPlatform().name("Amethyst Heap Dump").daemon().start(() -> {
            try {
                Files.createDirectories(file.getParent());
                final long start = System.nanoTime();
                bean.dumpHeap(file.toString(), gc);
                final long took = System.nanoTime() - start;

                Feedback.reply(
                    source,
                    Feedback.lines(List.of(
                        line(false, text("Saved ", GOOD))
                            .append(hover(text(file.getFileName().toString(), SECONDARY), text(file.toString(), DIM))),
                        sub(
                            text(size(Files.size(file)), INFORMATION)
                                .append(text(" in ", DIM))
                                .append(text(millis(took), INFORMATION))
                                .append(text(gc ? ": Live objects only" : ": Everything on the heap", DIM))
                        )
                    )),
                    true
                );
            } catch (final Throwable thrown) {
                AmethystUtils.LOGGER.error("Couldn't write the heap dump to {}", file, thrown);
                Feedback.failure(source, Feedback.error("Couldn't write the heap dump: " + thrown.getMessage()));
            } finally {
                DUMPING.set(false);
            }
        });

        return Command.SINGLE_SUCCESS;
    }
}
