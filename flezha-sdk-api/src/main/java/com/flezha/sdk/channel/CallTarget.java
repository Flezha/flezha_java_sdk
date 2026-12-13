package com.flezha.sdk.channel;

import java.util.List;
import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * The relay a {@link OutputChain#call call} reaches: a named instance (or a partition group,
 * whose member the request's key chooses), an instance of a factory, or, for a routed end, the
 * relay each {@link Routed} value names, limited to the factories {@link #only} lists.
 *
 * <pre>{@code
 * CallTarget.id("pricing")
 * CallTarget.factory("agent").create(false).channel("turn")
 * CallTarget.id("pricing").answerChannel("quotes")
 * CallTarget.routed().only("orders", "pricing")
 * }</pre>
 *
 * @param target the instance or partition group called, {@code null} for a factory call
 * @param factory the factory called, {@code null} for a call to a named instance
 * @param create whether a factory call starts the instance its key names when none holds it
 * @param channel the callee's entry channel the request enters on; its first when {@code null}
 * @param answerChannel the callee's channel whose output answers; its first output for the request
 *     when {@code null}
 * @param only the factories a routed end may reach, {@code null} for any other end
 */
public record CallTarget(
        @Nullable String target,
        @Nullable String factory,
        boolean create,
        @Nullable String channel,
        @Nullable String answerChannel,
        @Nullable List<String> only) {

    /** The instance, or partition group, named {@code id}. */
    @Nonnull
    public static CallTarget id(@Nonnull String id) {
        return new CallTarget(Objects.requireNonNull(id, "id"), null, true, null, null, null);
    }

    /**
     * An instance of {@code factory}: after a {@code keyBy}, the one whose id is the request's key,
     * started with the request when no instance holds it; without one, a new steps instance per
     * call.
     */
    @Nonnull
    public static CallTarget factory(@Nonnull String factory) {
        return new CallTarget(null, Objects.requireNonNull(factory, "factory"), true, null, null, null);
    }

    /**
     * A routed end: each value is a {@link Routed} naming its own relay and entry channel, which must
     * be an instance of a factory {@link #only} lists. A routed call starts no instance, and
     * registration refuses one without its list.
     */
    @Nonnull
    public static CallTarget routed() {
        return new CallTarget(null, null, false, null, null, List.of());
    }

    /** The factories a routed end may reach: at least one, at most 32. */
    @Nonnull
    public CallTarget only(@Nonnull String... factories) {
        return new CallTarget(target, factory, create, channel, answerChannel, List.of(factories));
    }

    /**
     * Whether a factory call starts the instance its key names when none holds it (the default);
     * {@code false} answers {@code relay.not_found} instead.
     */
    @Nonnull
    public CallTarget create(boolean create) {
        return new CallTarget(target, factory, create, channel, answerChannel, only);
    }

    /** The callee's entry channel the request enters on; its first when unset. */
    @Nonnull
    public CallTarget channel(@Nonnull String channel) {
        return new CallTarget(target, factory, create, Objects.requireNonNull(channel, "channel"), answerChannel, only);
    }

    /** The callee's channel whose output answers the call; its first output for the request when unset. */
    @Nonnull
    public CallTarget answerChannel(@Nonnull String answerChannel) {
        return new CallTarget(
                target, factory, create, channel, Objects.requireNonNull(answerChannel, "answerChannel"), only);
    }
}
