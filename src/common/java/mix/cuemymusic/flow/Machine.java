package mix.cuemymusic.flow;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A finite state machine over two enums: where a screen is, and what can happen to it. Every change of
 * state goes through {@link #fire}, which only follows a transition the machine declares, so a screen
 * can't end up somewhere its flow never planned: painting while a slider drags, holding an item after
 * the world closed.
 *
 * <p>Build one with {@link #builder}, then {@link #start} a running copy per screen. {@link #check}
 * finds the faults a flow can have: states nothing reaches, states nothing leaves, events nothing
 * handles, and states with no way back to the start.
 */
public final class Machine<S extends Enum<S>, E extends Enum<E>> {
    /** One arrow: in {@code from}, {@code event} goes to {@code to} if {@code guard} allows. */
    public record Transition<S, E>(S from, E event, S to, String guardName) {
    }

    private final String name;
    private final Class<S> states;
    private final Class<E> events;
    private final S initial;
    private final S home;
    private final Set<S> terminal;
    private final Map<S, Map<E, Rule<S>>> table;
    private final List<Transition<S, E>> transitions;

    private record Rule<S>(S to, BooleanSupplier guard, String guardName) {
    }

    private Machine(Builder<S, E> b) {
        this.name = b.name;
        this.states = b.states;
        this.events = b.events;
        this.initial = b.initial;
        this.home = b.home == null ? b.initial : b.home;
        this.terminal = b.terminal;
        this.table = b.table;
        this.transitions = List.copyOf(b.transitions);
    }

    public static <S extends Enum<S>, E extends Enum<E>> Builder<S, E> builder(String name, Class<S> states, Class<E> events, S initial) {
        return new Builder<>(name, states, events, initial);
    }

    public String name() {
        return name;
    }

    public S initial() {
        return initial;
    }

    public List<Transition<S, E>> transitions() {
        return transitions;
    }

    /** A running copy, in the initial state. */
    public Run<S, E> start() {
        return new Run<>(this);
    }

    /** A running copy whose guards read live values; {@code guards} maps each guard's name to its check. */
    public Run<S, E> start(Map<String, BooleanSupplier> guards) {
        Run<S, E> r = new Run<>(this);
        r.guards.putAll(guards);
        return r;
    }

    public static final class Builder<S extends Enum<S>, E extends Enum<E>> {
        private final String name;
        private final Class<S> states;
        private final Class<E> events;
        private final S initial;
        private S home;
        private final Set<S> terminal;
        private final Map<S, Map<E, Rule<S>>> table;
        private final List<Transition<S, E>> transitions = new ArrayList<>();

        private Builder(String name, Class<S> states, Class<E> events, S initial) {
            this.name = name;
            this.states = states;
            this.events = events;
            this.initial = initial;
            this.terminal = EnumSet.noneOf(states);
            this.table = new EnumMap<>(states);
        }

        /** In {@code from}, {@code event} goes to {@code to}. */
        public Builder<S, E> on(S from, E event, S to) {
            return on(from, event, to, null);
        }

        /**
         * In {@code from}, {@code event} goes to {@code to} only when the guard named {@code guard} holds;
         * a running copy supplies the check. Each state answers an event one way, so a second arrow for
         * the same state and event is a mistake and throws.
         */
        public Builder<S, E> on(S from, E event, S to, String guard) {
            Map<E, Rule<S>> row = table.computeIfAbsent(from, k -> new EnumMap<>(events));
            if (row.containsKey(event)) throw new IllegalStateException(name + ": " + from + " already answers " + event);
            row.put(event, new Rule<>(to, null, guard));
            transitions.add(new Transition<>(from, event, to, guard));
            return this;
        }

        /** {@code event} goes to {@code to} from every state that doesn't already answer it. */
        public Builder<S, E> fromAny(E event, S to) {
            for (S s : states.getEnumConstants()) {
                if (!table.getOrDefault(s, Map.of()).containsKey(event)) on(s, event, to);
            }
            return this;
        }

        /**
         * The state every other must be able to get back to, when it isn't the start: a screen that
         * loads once and then browses comes home to browsing, never to loading.
         */
        public Builder<S, E> home(S s) {
            home = s;
            return this;
        }

        /** States that end the flow on purpose, so having no way out isn't a fault. */
        @SafeVarargs
        public final Builder<S, E> terminal(S... states) {
            terminal.addAll(List.of(states));
            return this;
        }

        public Machine<S, E> build() {
            return new Machine<>(this);
        }
    }

    /** A machine in use: its current state, and the last few changes, for a bug report. */
    public static final class Run<S extends Enum<S>, E extends Enum<E>> {
        private final Machine<S, E> machine;
        private final Map<String, BooleanSupplier> guards = new LinkedHashMap<>();
        private final Map<S, List<Runnable>> enter;
        private final List<Consumer<Transition<S, E>>> listeners = new ArrayList<>();
        private final Deque<String> recent = new ArrayDeque<>();
        private S state;

        private Run(Machine<S, E> machine) {
            this.machine = machine;
            this.state = machine.initial;
            this.enter = new EnumMap<>(machine.states);
        }

        public S state() {
            return state;
        }

        public boolean is(S s) {
            return state == s;
        }

        @SafeVarargs
        public final boolean in(S... states) {
            for (S s : states) if (state == s) return true;
            return false;
        }

        /** Gives a guard its live check. */
        public Run<S, E> guard(String name, BooleanSupplier check) {
            guards.put(name, check);
            return this;
        }

        /** Runs {@code action} each time the machine enters {@code s}. */
        public Run<S, E> onEnter(S s, Runnable action) {
            enter.computeIfAbsent(s, k -> new ArrayList<>()).add(action);
            return this;
        }

        public Run<S, E> listen(Consumer<Transition<S, E>> l) {
            listeners.add(l);
            return this;
        }

        /** Whether {@code event} would do anything now. */
        public boolean can(E event) {
            Rule<S> r = machine.table.getOrDefault(state, Map.of()).get(event);
            return r != null && allowed(r);
        }

        private boolean allowed(Rule<S> r) {
            if (r.guardName() == null) return true;
            BooleanSupplier g = guards.get(r.guardName());
            if (g == null) throw new IllegalStateException(machine.name + ": no check for guard " + r.guardName());
            return g.getAsBoolean();
        }

        /** Follows {@code event} if the current state answers it; false, and no change, if it doesn't. */
        public boolean fire(E event) {
            Rule<S> r = machine.table.getOrDefault(state, Map.of()).get(event);
            if (r == null || !allowed(r)) return false;
            S from = state;
            state = r.to();
            if (recent.size() == 16) recent.removeFirst();
            recent.addLast(from + " -" + event + "-> " + state);
            Transition<S, E> t = new Transition<>(from, event, state, r.guardName());
            for (Consumer<Transition<S, E>> l : listeners) l.accept(t);
            if (from != state) for (Runnable a : enter.getOrDefault(state, List.of())) a.run();
            return true;
        }

        /** The last changes, oldest first. */
        public List<String> recent() {
            return List.copyOf(recent);
        }

        public Machine<S, E> machine() {
            return machine;
        }
    }

    public S home() {
        return home;
    }

    /** What {@link #check} found. Empty lists mean a sound flow. */
    public record Report(String machine, List<String> unreachable, List<String> deadEnds, List<String> unused, List<String> noWayBack) {
        public boolean ok() {
            return unreachable.isEmpty() && deadEnds.isEmpty() && unused.isEmpty() && noWayBack.isEmpty();
        }

        @Override
        public String toString() {
            if (ok()) return machine + ": sound";
            List<String> parts = new ArrayList<>();
            if (!unreachable.isEmpty()) parts.add("nothing reaches " + unreachable);
            if (!deadEnds.isEmpty()) parts.add("nothing leaves " + deadEnds);
            if (!unused.isEmpty()) parts.add("nothing answers " + unused);
            if (!noWayBack.isEmpty()) parts.add("no way home from " + noWayBack);
            return machine + ": " + String.join("; ", parts);
        }
    }

    /**
     * Checks the flow: every state reachable from the start, every state but the terminal ones has a way
     * out, every event is answered somewhere, and from every state home (the start, unless the flow names
     * another) can be reached again, so a player never gets stuck.
     */
    public Report check() {
        Set<S> reached = reach(initial);
        List<String> unreachable = new ArrayList<>(), deadEnds = new ArrayList<>(), unused = new ArrayList<>(), noWayBack = new ArrayList<>();
        for (S s : states.getEnumConstants()) {
            if (!reached.contains(s)) unreachable.add(s.name());
            boolean leaves = table.getOrDefault(s, Map.of()).values().stream().anyMatch(r -> r.to() != s);
            if (!leaves && !terminal.contains(s)) deadEnds.add(s.name());
            if (reached.contains(s) && !terminal.contains(s) && s != home && !reach(s).contains(home)) noWayBack.add(s.name());
        }
        Set<E> answered = EnumSet.noneOf(events);
        for (Transition<S, E> t : transitions) answered.add(t.event());
        for (E e : events.getEnumConstants()) if (!answered.contains(e)) unused.add(e.name());
        return new Report(name, unreachable, deadEnds, unused, noWayBack);
    }

    private Set<S> reach(S from) {
        Set<S> seen = EnumSet.of(from);
        Deque<S> todo = new ArrayDeque<>(List.of(from));
        while (!todo.isEmpty()) {
            S s = todo.pop();
            for (Rule<S> r : table.getOrDefault(s, Map.of()).values()) if (seen.add(r.to())) todo.push(r.to());
        }
        return seen;
    }

    /** The flow as a Mermaid state diagram, for the design notes. */
    public String mermaid() {
        StringBuilder b = new StringBuilder("stateDiagram-v2\n");
        b.append("    [*] --> ").append(initial.name()).append('\n');
        for (Transition<S, E> t : transitions) {
            b.append("    ").append(t.from().name()).append(" --> ").append(t.to().name()).append(" : ").append(t.event().name());
            if (t.guardName() != null) b.append(" [").append(t.guardName()).append(']');
            b.append('\n');
        }
        for (S s : terminal) b.append("    ").append(s.name()).append(" --> [*]\n");
        return b.toString();
    }
}
