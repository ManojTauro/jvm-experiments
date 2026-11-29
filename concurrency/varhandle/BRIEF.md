# Experiment: VarHandle from first principles

Goal: by the end you can explain, from your own measurements, **why VarHandle
exists, what it costs, where it breaks, and when to use it instead of
`AtomicLong`, `synchronized` or a `volatile` field**.

No code is provided. Every stage says what to build in words; you write all of
it from scratch in `src/varhandle/` (create the package yourself).

## Rules for every stage

1. **Predict first.** Write your prediction in your notes *before* running.
2. **Run.** Repeat at least 3 times; one run proves nothing in concurrency.
3. **Explain the gap** between prediction and result.
4. **Ask what could be lying to you** (each stage lists suspects).
5. Record it in `results/<date>-varhandle.md`: hypothesis, result, what
   surprised you, when it helps / when it doesn't.

Names, JEP numbers, flags and API signatures marked *(verify)* are from memory.

---

## Stage 1: the need for atomicity

**Build:** a `ProfileLong` class with a plain `long clicks` field and an
`onClick()` method that does `clicks++`. Start T threads; each calls
`onClick()` N times on the *same* profile. Join them, then print the expected
count (T × N) vs the actual count.

**Predict:**
- T = 1: actual == expected?
- T = 2 and T = 8, N = 1,000,000: how far off, and does it change run to run?

**Break it on purpose:** make the field `volatile`. Predict: fixed or not? Why?

**Suspects:** N too small (threads finish before the next one starts, so no
overlap). What N makes the race disappear, and what does that teach you about
testing concurrent code?

---

## Stage 2: the standard fix, and its hidden cost

**Build (2a, correctness):** two more versions of `ProfileLong`: one with
`synchronized onClick()`, one where `clicks` is an `AtomicLong`. Re-run
Stage 1's harness for both.

**Build (2b, memory):** allocate 1,000,000 profiles of each kind
(plain-`long` version and `AtomicLong` version) and keep them in an array so
they can't be garbage collected. Measure heap used before and after
(`Runtime.totalMemory() - freeMemory()`, after calling `System.gc()`).
Compute bytes per profile.

**Predict before running:** bytes per profile for each version, and the
difference. Draw the two memory layouts on paper first (object header,
fields, reference, second object).

**Suspects:**
- `System.gc()` is only a hint; repeat the measurement and look at the spread.
- Object headers and references differ with JVM flags. Run once with default
  flags and once with `-XX:+UseCompactObjectHeaders` (JEP 519, product in
  JDK 25 *(verify)*). Predict how each version changes.
- For exact layouts instead of heap arithmetic: OpenJDK JOL
  (`org.openjdk.jol:jol-core`), `ClassLayout.parseClass(X.class).toPrintable()`
  *(verify)*. Optional: add the jar as an IntelliJ library.

**Question to answer in your notes:** with 1,000,000 users, what does
`AtomicLong` cost in memory, in GC work, and in cache misses per `onClick()`?

---

## Stage 3: VarHandle on a plain field

**Build:** a fourth `ProfileLong` that keeps a plain `long clicks` field and gets
atomicity through a `VarHandle` (look up the field once, then use an atomic
add in `onClick()`).

**Predict:** correctness (Stage 1 harness) and memory (Stage 2b) compared with
the plain and `AtomicLong` versions.

**Read before building:**
- `java.lang.invoke.VarHandle` javadoc, class description (access modes,
  "Memory order effects").
- `MethodHandles.Lookup.findVarHandle`, and why a `Lookup` is needed at all
  (access checking: who is allowed to touch a private field?).

---

## Stage 4: limitations (break it on purpose)

For each, **predict: compile error, exception at class initialisation,
exception at first call, or silently works?** Then try it.

1. Misspell the field name in the lookup.
2. Look it up with the wrong type (`int.class` for a `long` field).
3. Pass an `int` literal (`1`) where the atomic add expects a `long`.
   Then repeat on a handle obtained via `withInvokeExactBehavior()`.
   Read the javadoc section on invocation behaviour to explain the difference.
4. Pass the wrong object as the first argument (say, a `String`).
5. Remove `static` and/or `final` from the handle field. Still correct?
   (Keep this for Stage 6: does it change speed?)

**Question to answer:** compared with `AtomicLong`, where did type safety go?
Who catches your mistakes now, and when?

---

## Stage 5: access modes ("strength" of an access)

**Build:** a stop-flag experiment. A worker thread loops while a plain
`boolean stop` is false, doing trivial work (increment a local counter). Main
sleeps 1 second, sets `stop = true`, then joins the worker with a 5-second
timeout and prints whether it exited or hung.

**Predict:** exits or hangs? Then make three variants and predict each:
1. plain field
2. plain field read/written via VarHandle in **opaque** mode
3. `volatile` field

**Break it on purpose:**
- Put a `System.out.println` inside the loop body. Predict whether the plain
  version still hangs. Why would adding I/O hide the bug?
- Run the plain version with `-Xint` (interpreter only, no JIT). Predict.

**Suspects:** the hang depends on the JIT compiling the loop. A loop that
finishes too quickly, or one whose body the JIT can't see through, may never
show the bug. What does that say about "it worked when I tested it"?

**Extension (reasoning, not reproduction):** main writes `reason = "deploy"`
(a plain field) and *then* sets the flag. After the loop, the worker prints
`reason`. Which modes guarantee the worker sees `"deploy"`: opaque, release
(write) + acquire (read), volatile? On x86 you will likely never see it fail
(x86 is TSO; you met this in Phase 1). Argue it from the javadoc's memory
order rules, then check against the jcstress samples in
`org.openjdk.jcstress.samples.jmm`.

---

## Stage 6 (optional, later): performance

Compare increment throughput for `synchronized`, `AtomicLong`, VarHandle
(`static final`), VarHandle (not `final`), and `AtomicLongFieldUpdater`, at
1 thread and 8 threads.

**Write your hypothesis first**, including what result would disprove it.

**Warning:** a hand-rolled timing loop will mislead you (JIT warm-up,
dead-code elimination, GC, a noisy host). Do this stage properly with JMH,
which arrives in Phase 11; until then, treat any hand-timed number as a
rumour, not evidence.

---

## Stage 7: where real systems use it

1. Find which `java.util.concurrent` classes look up VarHandles:
   ```
   mkdir -p /tmp/jdksrc && cd /tmp/jdksrc
   unzip -q -o "$JAVA_HOME/lib/src.zip" 'java.base/java/util/concurrent/*'
   grep -rl findVarHandle .
   ```
2. Pick two of those classes. For each, explain *why* the authors used a
   VarHandle on a field instead of an `AtomicX` object. (Hint: how many
   instances of that class exist at runtime?)
3. Open `AtomicLong.java` itself. What does it use internally?

---

## Wrap-up: write this table yourself, from your evidence

| | Your answer, with the stage that proves it |
|---|---|
| The problem VarHandle solves | |
| Strengths over `AtomicLong` | |
| Strengths over `volatile` field | |
| Limitations / sharp edges | |
| Use it when | |
| Don't use it when | |

## Reading (verify titles and links)

- `java.lang.invoke.VarHandle` javadoc (JDK 25)
- JEP 193: Variable Handles
- Doug Lea, "Using JDK 9 Memory Order Modes"
- Aleksey Shipilëv, "Java Memory Model Pragmatics"
- The jcstress samples you were reading (`BasicJMM_02_AccessAtomicity` and
  neighbours)
