package com.flezha.sdk.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.flezha.sdk.FlezhaException;
import java.util.List;
import java.util.Map;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * One request of a routed call end ({@link CallTarget#routed()}): the relay and entry channel it
 * goes to, the key that chooses a partition group's member, and the value, which is all the call
 * sends, as {@link PlainPayload} writes it: a text value as it stands, anything else as JSON. A
 * {@code Response<Routed, A>}'s request holds the value it sent.
 *
 * <pre>{@code
 * Routed.of("pricing-eu", "quote", order)
 * Routed.fromTool(ctx.callable(), toolName, arguments)
 * }</pre>
 */
public record Routed(String relay, String channel, @Nullable String key, JsonNode value) {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** {@code value} to the entry channel {@code channel} of {@code relay}. */
    @Nonnull
    public static Routed of(@Nonnull String relay, @Nonnull String channel, @Nullable Object value) {
        return new Routed(relay, channel, null, JSON.valueToTree(value));
    }

    /** The same request to the member of a partition group that {@code key} chooses. */
    @Nonnull
    public Routed withKey(@Nonnull String key) {
        return new Routed(relay, channel, key, value);
    }

    /**
     * The request a model's tool call names: the entry of {@code callable} called {@code name}, its
     * {@code arguments} split into relay, key and value as the MCP endpoint splits them. A name
     * {@code callable} does not hold throws {@code relay.not_allowed}.
     */
    @Nonnull
    public static Routed fromTool(@Nonnull List<Callable> callable, @Nonnull String name, @Nonnull JsonNode arguments) {
        Callable entry = callable.stream()
                .filter(c -> c.name().equals(name))
                .findFirst()
                .orElseThrow(() -> FlezhaException.of(
                        "relay.not_allowed",
                        Map.of(
                                "target",
                                name,
                                "only",
                                String.join(
                                        ", ",
                                        callable.stream()
                                                .map(Callable::factory)
                                                .distinct()
                                                .toList()))));
        ObjectNode args = arguments.isObject() ? ((ObjectNode) arguments).deepCopy() : JSON.createObjectNode();
        JsonNode relay = args.remove("relay");
        JsonNode key = args.remove("key");
        JsonNode value = entry.argument() == null ? args : args.path(entry.argument());
        return new Routed(
                relay == null ? "" : relay.asText(),
                entry.channel(),
                key != null && key.isTextual() ? key.asText() : null,
                value.isMissingNode() ? JSON.nullNode() : value);
    }
}
