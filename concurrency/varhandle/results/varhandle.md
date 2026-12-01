# VarHandle — learning log

## 1. `clicks++` is not atomic
- **Idea:** `++` is three steps: read, add 1, write. Two threads can read the same value, so one update gets lost.
- **Saw:** T=5, N=1M → actual < expected, different every run. T=1 → always equal.
- **Why:** with one thread there is nothing to interleave with. A race needs two or more threads touching the same field at the same time.

## 2. Start all, then join all
- **Idea:** start every thread in one loop, then join every thread in a second loop.
- **Why:** start and join in the same loop would run the threads one at a time, so there's no race to see.
- **Gotcha:** `join()` on a thread that has already finished returns straight away, so the order you join in doesn't matter.
- **Bonus:** after `join()` returns, `main` is guaranteed to see everything that thread wrote (join is a happens-before edge). That's why reading `profile.clicks` after joining is safe.

## 3. `volatile` doesn't fix `++`
- **Saw:** made `clicks` volatile → still loses updates.
- **Idea:** volatile = **visibility** (each read sees the latest write) + ordering. It does **not** give **atomicity** (nothing can happen between the read and the write).
- **Why:** both threads can read 5 (a fresh value, correctly), both compute 6, both write 6 → one click lost. Every single read and write was "visible"; the gap between them is the problem.
- **Rule:** volatile works when one thread writes and the others only read (e.g. a stop flag). It fails for read-modify-write (`++`, `+=`, check-then-act).

## 4. Small N hides the race
- **Saw:** N=10 → no lost updates, though the code is still broken.
- **Why:** starting a thread takes far longer than 10 `++` calls. Each thread finishes before the next one starts, so they never overlap.
- **Measured** (each thread records `nanoTime` before/after its loop; JDK 25, T=5):
  - N=10: each thread's loop takes ~0.5–4.5 µs; gap from one thread's end to the next one's start (`start[i+1] − end[i]`) is ~17–118 µs → no overlap. Closest call: 0.9 µs gap.
  - N=1M run 1: every thread runs ~23–30 ms, all windows overlap → 1.4M lost.
  - Rerun 2026-11-26 (screenshots used in the X post): N=10 loops ~0.4–7.6 µs, gaps ~16–151 µs; once, two threads overlapped for ~0.3 µs and still 0 lost.
- **Lesson:** a race only shows up if threads overlap **long enough** for two `++` to collide. A brief overlap can still pass. A passing test isn't proof the code is correct.

## 5. The JIT can "hide" the race
- **Saw:** plain `long`, N=1M → runs 1–2 lose updates; runs 3–10 are always exact. With `-Xint` (no JIT): loses updates on every run, and it's slower.
- **Why:** once the loop is hot, the JIT inlines `onClick()` and, since a plain field may be assumed to be touched by no other thread, turns the loop into roughly one read, `+ N`, one write (`clicks = clicks + N`, not `= N`). Each thread's work shrinks to nanoseconds, so threads stop overlapping.
- **Measured:** N=1M loop time per thread: run 1 ≈ 23–30 ms → run 2 ≈ 0.8–2.4 ms → run 3 ≈ **50–90 ns**. A million real increments can't run in 50 ns, so the loop was collapsed.
- **Varies per launch:** in one 2026-11-26 run, run 3 still took ~0.6–4.6 ms and lost 2.05M; in the next, run 3 took 0.1 µs and was exact. When the JIT kicks in isn't fixed.
- **PrintCompilation (2026-11-28):** `onClick` reached C2 (tier 4) at ~39 ms. The loop was OSR-compiled by C1, then C2; the C2 OSR was dropped once ("uncommon trap") during run 1. The full C2 compile of the thread lambda landed at ~91 ms, during run 2, and runs 3+ were exact: new threads start straight in C2 code.
- **Control runs (2026-11-28, 10 runs each):** `-Xint` → lost ~2.8–3.7M every run, loops ~80–185 ms. `-XX:CompileCommand=dontinline,varhandle.Profile::onClick` → lost ~2.6–3.6M every run, loops ~18–46 ms (C2 still on). So inlining `onClick` is what lets the loop collapse.
- **Still broken:** if two threads did overlap, a whole 1,000,000 would be lost in one go. The race is still there, just rarer and bigger. **Seen 2026-11-28:** run 3 lost exactly 4,000,000 (final count 1M: all 5 threads read 0 and wrote 1M), then runs 4–10 were exact.
- **volatile:** forbids this. Every `++` must really read and write memory, so the writes can't be merged. **Confirmed 2026-11-28:** lost ~2.5–3.2M every run, loops ~99–116 ms (5× slower than plain + `dontinline`). Volatile brings the bug back into view, costs speed, and is still broken.
- **Lesson:** results depend on the JIT tier. Warm-up changes behaviour, so the run you test may not be the code you ship.

## 6. `synchronized` fixes it (Stage 2a)
- **Saw (2026-11-28, T=5, N=1M, 10 runs):** lost 0 every run, **with** OVERLAP every run. Longest loop 824 / 642 ms in runs 1–2, then 76–188 ms in runs 3–10.
- **Why correct:** threads still run at the same time, but only one can be inside `onClick()` at once, so read-add-write can't interleave. Overlap + 0 lost is a pass that means something (plain `long` only passed *without* overlap).
- **Why faster after warm-up:** C2 inlines `onClick`, so lock/unlock become inline code; an uncontended lock is one CAS on the object header; a contended one spins briefly, then parks (OSTEP ch. 28 two-phase lock). C2 may also coarsen the lock across unrolled iterations *(unverified: compare with `-XX:-EliminateLocks`)*. Biased locking is gone (removed JDK 18).
- **Why never 0.1 µs:** each unlock must publish the value to the next thread that locks (happens-before), so the loop can't be merged. Later-run time is mostly threads waiting their turn.
- **Spread:** 76–188 ms across runs 3–10: lock queueing + host noise. Hand-timed numbers are rough until Stage 6 (JMH).

## 7. Context switches: sync parks, atomic doesn't
- **Saw (2026-11-28, `cs.sh`: GNU `time -v`, T=5, N=1M, 10 runs per JVM, 3 reps):** voluntary context switches: atomic T=1 ~360–460 (JVM noise floor), atomic T=5 ~550–730, sync T=5 ~139k–185k (~300×).
- **Why:** each voluntary switch is a thread giving up its CPU to sleep. Contended `synchronized` parks losing threads (futex: sleep, then a kernel wake-up). AtomicLong losers wait in hardware for the cache line and never enter the kernel. ~150k parks / 50M increments ≈ 0.3% of acquisitions (estimate), but each park costs far more than a CAS.
- **Lesson:** AtomicLong's edge under contention is avoiding the OS, not a faster instruction. Open: counts are per JVM (all 10 runs), so it's not yet shown that parking causes the slow runs 1–2.

## 8. AtomicLong: 5 threads slower than 1 for the same work
- **Saw (2026-11-29, same 5M increments in total, 10 runs per JVM):** 1 thread × 5M → 24.2–34.6 ms (median ~27). 5 threads × 1M → 70.5–139.2 ms (median ~114), lost 0 with OVERLAP every run. More threads, **~4× slower**. An earlier run (2026-11-28) gave the same picture: 25.0–35.0 vs 69.5–131.9 ms.
- **Screenshot:** ![atomic 5 vs 1 threads](img/2026-11-29-atomic-5-vs-1-threads.png)
- **Per increment:** 1 thread: 27 ms / 5M ≈ **5 ns** (the line stays in one core's L1). 5 threads: ~100 ms / 5M ≈ **20 ns**, one after another.
- **Why (my explanation, not measured yet):** to increment, a core must own the counter's 64-byte cache line exclusively (MESI: read-for-ownership, other copies → Invalid, owner → Modified). With 5 threads the line can only be in one place, so they take turns (serialised), and almost every turn moves the line to another core (a cache-to-cache transfer, typically ~40–80 ns; the 20 ns average is lower because a core sometimes gets a few increments in before losing the line).
- **No retries:** the JDK source shows a CAS loop (`weakCompareAndSetLong`), but `Unsafe.getAndAddLong` is an intrinsic and on x86 C2 emits a single `LOCK XADD` *(from the source, not yet checked in the assembly)*. The cost is the line moving, not failed CASes.
- **Spread:** 5T swings ~2× (70–139 ms) vs ~1.4× for 1T. Likely thread placement on the hybrid CPU (P-cores vs E-cores) plus which cores share the line. Unverified.
- **Open:** prove it's the line, not something else. Next: `atomic-own` (one counter per thread; prediction ~40 ms, range 20–80, vs ~5 ms if each counter had its own line, since the 5 counters likely share 2–4 lines: false sharing). Also `perf stat -e cache-misses` for 1T vs 5T.

## 9. Own counter per thread: still slow (false sharing)
- **Predicted:** each thread has its own `AtomicLong`, so no contention: ~5 ms per thread, ~5× faster than 1 thread.
- **Saw (2026-11-29, T=5, N=1M):** lost 0; longest loop 28–62 ms, median **~37 ms**. Shared counter: median ~80 ms. 1 thread × 5M: median ~29 ms.
- **Why (not measured yet):** the counters sit next to each other in memory, so several share a 64-byte cache line. Each thread has its own counter, but not its own line. Writing c1 invalidates the whole line, so c0's thread has to fetch it back. This is **false sharing**.
- **Fix:** pad each counter so no other counter is within 64 bytes of it: 56 bytes (7 longs) after `value`, e.g. `PaddedAtomicLong extends AtomicLong { long p1…p7; }`.
- **Prediction for padded:** ~5–10 ms → false sharing confirmed. ~15–25 ms → partly; try 128-byte padding. ~35 ms → false sharing wasn't the cause.

## 10. Padding fixes it: false sharing confirmed
- **Saw (2026-11-29, `atomic-own-pad`, T=5, N=1M):** lost 0; runs 3–10: **6.5–7.4 ms**. Runs 1–2: ~19 ms (JIT warm-up).
- **Counter:** `PaddedAtomicLong extends AtomicLong { long p1…p7; }`, 56 bytes after `value`, so no two counters share a line.
- **Result vs prediction:** predicted ~5–10 ms → matches.

  | Variant (T=5 unless noted, rerun of all four after the fix) | Average |
  |---|---|
  | 1 thread × 5M | ~30 ms |
  | shared counter | ~75 ms |
  | own counter | ~35 ms |
  | own counter, padded | **~6 ms** |

- **Lesson:** separate variables aren't enough; separate cache lines are. Only the memory layout changed, and it got ~6× faster. Padded is also ~5× faster than 1 thread: the first time 5 threads actually beat 1.
