# Racy counter → synchronized → AtomicLong → VarHandle

**Question:** why does `clicks++` lose updates, what does each fix cost, and when is a `VarHandle` on a plain field the right tool?

Every result below was predicted first, then measured. The full log, with the reasoning and the dead ends, is in [`results/varhandle.md`](results/varhandle.md). The stage-by-stage brief is in [`BRIEF.md`](BRIEF.md).

## Findings so far

| # | Finding | Evidence |
|---|---|---|
| 1 | `clicks++` is read, add, write; 5 threads × 1M lose millions of updates | log §1 |
| 2 | `volatile` doesn't fix it: visibility isn't atomicity | log §3 |
| 3 | Small N (10) never loses updates: threads finish before the next one starts | log §4 |
| 4 | The JIT can hide the race: once C2 inlines `onClick`, the loop collapses to ~one write, threads stop overlapping and runs come out exact | log §5 |
| 5 | `synchronized` → 0 lost **with** overlap; much slower before warm-up (824 ms → ~100 ms) | log §6 |
| 6 | Contended `synchronized` parks threads (~150k voluntary context switches); `AtomicLong` stays out of the kernel (~600) | log §7 |
| 7 | `AtomicLong`, same 5M total increments: 1 thread ~27 ms, 5 threads ~114 ms (medians). Adding threads makes it ~4× slower; likely one shared cache line bouncing between cores (not yet measured) | log §8 |
| 8 | One `AtomicLong` per thread is still slow (~35 ms): the counters share cache lines (false sharing) | log §9 |
| 9 | Padding each counter to its own line: ~6 ms, ~6× faster than unpadded, ~12× faster than one shared counter, ~5× faster than 1 thread | log §10 |

## Run it

Plain `javac`/`java`, no build tool. Needs JDK 25.

```bash
./run.sh <plain|sync|atomic|atomic-own|atomic-own-pad> <threads> <increments per thread>
./run.sh atomic 5 1000000

./run.sh jit plain 5 1000000                     # + PrintCompilation, filtered
JAVA_OPTS="-Xint" ./run.sh plain 5 1000000       # interpreter only, no JIT
./cs.sh                                          # context switches per variant (needs GNU time)
```

Each invocation does 10 runs in one JVM, so you can watch JIT warm-up change the results. Columns: updates lost, slowest thread's loop time, and whether any two threads' loops overlapped in time.

## Environment

| | |
|---|---|
| JDK | OpenJDK 25.0.2+10 |
| CPU | Intel Core i7-1360P: hybrid, 4 P-cores (2 threads each) + 8 E-cores = 16 threads |
| OS | Linux 7.0 (laptop, not isolated) |

Hand-timed numbers on a laptop are rough. The hybrid CPU adds spread: a thread can land on a P-core or an E-core. Treat the times as orders of magnitude; the JMH stage will firm them up.
