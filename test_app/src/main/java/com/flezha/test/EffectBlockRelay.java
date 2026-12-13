package com.flezha.test;

import com.flezha.sdk.channel.ChannelBuilder;
import com.flezha.sdk.relay.Relay;
import com.flezha.sdk.tasklet.Ctx;
import com.flezha.sdk.tasklet.Tasklet;
import com.flezha.sdk.tasklet.TaskletException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Mirror of the Rust test app's {@code effect_block_steps}: the one tasklet makes two outside
 * calls side by side through {@code ctx.effect}, the second blocking in its function until
 * released. The input names a file each function appends one line to per run, so a SIGKILL after
 * the first was kept and a resume on a released runner shows whether either ran again.
 */
public final class EffectBlockRelay implements Relay {

    @Override
    public String factoryId() {
        return "effect_block_steps";
    }

    @Override
    public Run run() {
        return Run.steps();
    }

    @Override
    public Durable durable() {
        return TestEnv.fixtureDurable();
    }

    @Override
    public void channels(ChannelBuilder c) {
        c.input(String.class, "in").into(EffectBlock.class);
    }

    static String countRun(String path) {
        try {
            Files.writeString(
                    Path.of(path), "ran\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return "answer";
    }

    @Tasklet.Spec(name = "effect_block")
    public static final class EffectBlock extends NoStateStep {
        @Override
        public void run(String input, Ctx<Void, String> ctx) throws TaskletException {
            CompletableFuture<String> search = CompletableFuture.supplyAsync(() -> {
                try {
                    return ctx.effect("search", String.class, () -> {
                        StepsE2eGate.blockUntilReleased();
                        return countRun(input);
                    });
                } catch (TaskletException e) {
                    throw new CompletionException(e);
                }
            });
            ctx.effect("model", String.class, () -> countRun(input));
            search.join();
        }
    }
}
