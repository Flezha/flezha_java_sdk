package com.flezha.sdk.runtime.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flezha.sdk.FlezhaException;
import com.flezha.sdk.channel.CallTarget;
import com.flezha.sdk.channel.Callable;
import com.flezha.sdk.channel.Routed;
import com.flezha.sdk.runtime.relay.RelayClassRegistry;
import com.flezha.sdk.tasklet.Ctx;
import com.flezha.sdk.tasklet.Tasklet;
import com.flezha.sdk.tasklet.TaskletException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * An emit on a channel that ends in a call: each request the call chain makes leaves as a plugin
 * output keyed by the chain, and an outcome on the Response channel reaches the tasklet decoded.
 */
class CallDispatchTest extends DispatchTestBase {

    /** Channel ids: 0 {@code in}, 1 {@code ask}, 2 {@code ask.response}. */
    public static final class CallOp extends Op {
        public CallOp() {
            super("call_op", c -> c.input(String.class, "in")
                    .into(AskTask.class)
                    .named("ask")
                    .filter(value -> !value.startsWith("drop"))
                    .flatMap(String.class, value -> List.of(value, value + "!"))
                    .keyBy(value -> value.substring(0, value.indexOf(':')))
                    .call(CallTarget.factory("agent"), String.class, 500)
                    .map(
                            String.class,
                            response -> "answered " + response.request() + "=" + response.answer() + "@"
                                    + response.target())
                    .into(AskTask.class));
        }
    }

    /** Channel ids: 0 {@code in}, 1 {@code route}, 2 {@code route.response}. */
    public static final class RoutedOp extends Op {
        public RoutedOp() {
            super("routed_op", c -> c.input(String.class, "in")
                    .into(RouteTask.class)
                    .named("route")
                    .call(CallTarget.routed().only("pricing"), String.class, 500)
                    .map(String.class, response -> response.request().value().asText() + "=" + response.answer())
                    .into(RouteTask.class));
        }
    }

    @Tasklet.Spec(name = "route_task")
    public static final class RouteTask implements Tasklet<String, Void, Routed> {
        @Override
        public void run(String input, Ctx<Void, Routed> ctx) throws TaskletException {
            ctx.emit(Routed.of(input, "quote", input).withKey("eu"));
        }
    }

    @Tasklet.Spec(name = "ask_task")
    public static final class AskTask extends Task<String> {
        public AskTask() {
            super((input, ctx) -> ctx.emit(input));
        }
    }

    @Test
    @DisplayName("each request the call chain makes leaves as a plugin output keyed by the chain")
    void eachRequestLeavesAsAPluginOutputKeyedByTheChain() {
        RelayClassRegistry.registerClass(CallOp.class);
        ItemEffect effect = soleEffect(work("call_op", 0, Optional.empty(), 1, input(0, "s1:hi", 1_000)));

        assertThat(effect.outputs()).hasSize(2);
        assertThat(effect.outputs()).allSatisfy(output -> {
            assertThat(output.target()).isEqualTo(new OutputTarget.Plugin("ask"));
            assertThat(output.key()).contains("s1");
        });
        assertThat(effect.outputs().stream()
                        .map(output -> new String(output.payload(), StandardCharsets.UTF_8))
                        .toList())
                .containsExactly("s1:hi", "s1:hi!");
    }

    @Test
    @DisplayName("a value the call chain filters out makes no request")
    void aValueTheCallChainFiltersOutMakesNoRequest() {
        RelayClassRegistry.registerClass(CallOp.class);
        ItemEffect effect = soleEffect(work("call_op", 0, Optional.empty(), 1, input(0, "drop:x", 1_000)));

        assertThat(effect.outputs()).isEmpty();
    }

    @Test
    @DisplayName("an outcome on the Response channel reaches the tasklet as a decoded Response")
    void anOutcomeReachesTheTaskletDecoded() {
        RelayClassRegistry.registerClass(CallOp.class);
        String envelope =
                "{\"call\":\"c\",\"target\":\"s1\",\"created\":true," + "\"request\":\"czE6aGk=\",\"value\":\"b2s=\"}";
        ItemEffect effect = soleEffect(work("call_op", 0, Optional.empty(), 1, input(2, envelope, 1_000)));

        assertThat(effect.outputs())
                .as("the tasklet emits the answer line, which the call chain sends on as its own requests")
                .hasSize(2)
                .first()
                .satisfies(output -> {
                    assertThat(new String(output.payload(), StandardCharsets.UTF_8))
                            .isEqualTo("answered s1:hi=ok@s1");
                    assertThat(output.key()).contains("answered s1");
                });
    }

    @Test
    @DisplayName("a routed request leaves for the relay and channel its Routed names, and its outcome reads back")
    void aRoutedRequestLeavesWhereItsRoutedNames() {
        RelayClassRegistry.registerClass(RoutedOp.class);
        Output request = soleEffect(work("routed_op", 0, Optional.empty(), 1, input(0, "pricing-eu", 1_000)))
                .outputs()
                .getFirst();

        assertThat(request.target()).isEqualTo(new OutputTarget.Plugin("route"));
        assertThat(request.key()).contains("eu");
        assertThat(new String(request.payload(), StandardCharsets.UTF_8)).isEqualTo("pricing-eu");
        assertThat(request.metadata())
                .contains(Map.entry("flz.call", "pricing-eu"), Map.entry("flz.call_channel", "quote"));

        String envelope = "{\"call\":\"c\",\"target\":\"pricing-eu\",\"created\":false,"
                + "\"request\":\"cQ==\",\"value\":\"b2s=\"}";
        Output next = soleEffect(work("routed_op", 0, Optional.empty(), 1, input(2, envelope, 1_000)))
                .outputs()
                .getFirst();
        assertThat(next.metadata()).contains(Map.entry("flz.call", "q=ok"));
    }

    @Test
    @DisplayName("a tool call splits into relay, key and value; a name the list lacks is relay.not_allowed")
    void aToolCallSplitsIntoRelayKeyAndValue() throws Exception {
        ObjectMapper json = new ObjectMapper();
        List<Callable> callable = List.of(
                new Callable("pricing_quote", "", json.createObjectNode(), "pricing", "quote", null),
                new Callable("pricing_note", "", json.createObjectNode(), "pricing", "note", "text"));

        Routed quote = Routed.fromTool(
                callable,
                "pricing_quote",
                json.readTree("{\"relay\":\"pricing-eu\",\"key\":\"eu\",\"pair\":\"EURUSD\"}"));
        assertThat(quote).isEqualTo(new Routed("pricing-eu", "quote", "eu", json.readTree("{\"pair\":\"EURUSD\"}")));
        Routed note =
                Routed.fromTool(callable, "pricing_note", json.readTree("{\"relay\":\"pricing-us\",\"text\":\"hi\"}"));
        assertThat(note).isEqualTo(new Routed("pricing-us", "note", null, json.readTree("\"hi\"")));
        assertThatThrownBy(() -> Routed.fromTool(callable, "orders_take", json.createObjectNode()))
                .isInstanceOfSatisfying(FlezhaException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("relay.not_allowed");
                    assertThat(refused.details())
                            .containsEntry("target", "orders_take")
                            .containsEntry("only", "pricing");
                });
    }
}
