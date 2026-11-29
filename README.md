# jvm-experiments

Small, reproducible experiments on how the JVM really behaves: concurrency, JIT, memory, new JDK features, and how the JVM talks to the OS.

Each experiment follows the same loop: **question → prediction → measurement → explain the gap**. Each one lives in its own folder with its source, a one-command run script, and a log of the results, including the predictions that were wrong.

## Experiments

| Experiment | One-line finding | Post |
|---|---|---|
| [concurrency/varhandle](concurrency/varhandle) | A racy counter can pass at small N or once the JIT has warmed up; the fixes cost very different things (locks park threads, atomics bounce a cache line) | [5 threads vs 1](https://x.com/189ef30f2f2243f/status/2127048255254978719) |

## Layout

```
concurrency/     races, atomics, VarHandle, false sharing, memory model
jit/             inlining, escape analysis, deopt, intrinsics
memory/          object layout, GC, allocation, off-heap
benchmarking/    JMH and its pitfalls
jdk-features/    virtual threads, structured concurrency, FFM, Vector API, …
os-interaction/  syscalls, page cache, mmap, context switches
data-engines/    columnar scans, SIMD, joins
```

Folders get created as experiments land. Each post links to a git tag (`x/<date>-<slug>`), so the linked code always matches the numbers in the post.

Environment for each experiment is in its README. Numbers come from a laptop: read them as orders of magnitude, not benchmarks.
