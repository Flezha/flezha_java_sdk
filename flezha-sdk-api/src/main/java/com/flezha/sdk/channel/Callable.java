package com.flezha.sdk.channel;

import com.fasterxml.jackson.databind.JsonNode;
import javax.annotation.Nullable;

/**
 * One channel a routed call end may reach, in the shape {@code tools/list} on the controller's MCP
 * endpoint gives it ({@code name}, {@code description}, {@code inputSchema}), with the factory and
 * the entry channel it reaches.
 *
 * @param argument the tool argument holding the request value, {@code null} when the value's
 *     properties sit beside {@code relay} and {@code key}
 */
public record Callable(
        String name,
        String description,
        JsonNode inputSchema,
        String factory,
        String channel,
        @Nullable String argument) {}
