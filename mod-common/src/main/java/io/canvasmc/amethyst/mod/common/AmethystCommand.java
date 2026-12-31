package io.canvasmc.amethyst.mod.common;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.canvasmc.amethyst.ProfilerException;
import io.canvasmc.amethyst.profile.Profile;
import io.canvasmc.amethyst.profile.ProfileSettings;
import io.canvasmc.amethyst.proto.StopReason;
import io.canvasmc.amethyst.sampler.SamplerSettings;
import io.canvasmc.amethyst.upload.ProfileOutcome;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

public final class AmethystCommand {
    public static final Predicate<CommandSourceStack> ADMINS =
        Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));

    private AmethystCommand() {
    }

    public static void register(
        final CommandDispatcher<CommandSourceStack> dispatcher,
        final MinecraftPlatform platform,
        final Predicate<CommandSourceStack> permission
    ) {
        dispatcher.register(
            Commands.literal("amethyst")
                .requires(permission)
                .then(
                    Commands.literal("start")
                        .executes((context) -> start(platform, context.getSource(), 0))
                        .then(
                            Commands.argument("seconds", seconds())
                                .executes((context) -> start(
                                    platform,
                                    context.getSource(),
                                    context.getArgument("seconds", Integer.class)
                                ))
                        )
                )
                .then(Commands.literal("stop").executes((context) -> stop(context.getSource())))
                .then(Commands.literal("cancel").executes((context) -> cancel(context.getSource())))
        );
    }

    private static ArgumentType<Integer> seconds() {
        try {
            return IntegerArgument.integer(1);
        } catch (final NoClassDefFoundError _) {
            return IntegerArgumentType.integer(1);
        }
    }

    private static int start(final MinecraftPlatform platform, final CommandSourceStack source, final int seconds) {
        final Profile profile;
        try {
            profile = Profile.start(
                platform,
                new ProfileSettings(
                    platform.reports(),
                    SamplerSettings.DEFAULT,
                    ProfileSettings.DEFAULT_METRIC_INTERVAL,
                    ProfileSettings.defaultPartInterval(platform),
                    Duration.ofSeconds(seconds),
                    List.of(),
                    Worlds.SECTION_SHIFT,
                    null,
                    source.getTextName()
                )
            );
        } catch (final ProfilerException thrown) {
            source.sendFailure(Component.literal(thrown.getMessage()));
            return 0;
        }

        reply(source, seconds == 0 ? "Profiling until /amethyst stop" : "Profiling for " + seconds + " seconds");

        profile.finished().whenComplete((outcome, thrown) -> source.getServer().execute(() -> {
            switch (outcome) {
                case ProfileOutcome.Uploaded uploaded -> source.sendSuccess(
                    () -> Component.literal("Uploaded the profile: ").append(link(uploaded.url())),
                    true
                );
                case ProfileOutcome.Saved saved when saved.uploadError() == null ->
                    reply(source, "Saved the profile to " + saved.file());
                case ProfileOutcome.Saved saved -> source.sendFailure(Component.literal(
                    "Couldn't upload the profile (" + saved.uploadError() + "), saved it to " + saved.file()
                ));
                case null -> {
                    if (!(thrown instanceof CancellationException)) {
                        source.sendFailure(Component.literal("The profile couldn't be saved, check the log"));
                    }
                }
            }
        }));
        return 1;
    }

    private static int stop(final CommandSourceStack source) {
        final Profile profile = Profile.active();
        if (profile == null) {
            source.sendFailure(Component.literal("Nothing is being profiled"));
            return 0;
        }

        reply(source, "Stopping the profile");
        profile.stop(StopReason.STOP_REASON_COMMAND);
        return 1;
    }

    private static int cancel(final CommandSourceStack source) {
        final Profile profile = Profile.active();
        if (profile == null) {
            source.sendFailure(Component.literal("Nothing is being profiled"));
            return 0;
        }

        reply(source, "Cancelled the profile");
        profile.cancel();
        return 1;
    }

    private static Component link(final URI url) {
        return Component.literal(url.toString()).withStyle((style) -> style
            .withColor(ChatFormatting.AQUA)
            .withUnderlined(true)
            .withClickEvent(new ClickEvent.OpenUrl(url))
        );
    }

    private static void reply(final CommandSourceStack source, final String message) {
        source.sendSuccess(() -> Component.literal(message), true);
    }
}
