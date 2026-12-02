# The Android loader: game code as a real shared object, game data in a fixed RW window

Status: **design, with a skeleton that compiles and has never run.** The skeleton is
`host/android.c` in the port checkout (`/home/deck/workspace/port-loader`). It is compiled for
`aarch64-linux-android26` with NDK r29 and links as a `.so`; nothing in it has been executed on a device or an emulator. Every claim below is either a quoted `file:line` from this
repository or the output of a command recorded in §9.

Companion files: `host/android.c` (skeleton), §6 for the build changes,
`tools/` for the experiments in §9 (`/home/deck/.hermes/cache/scratch/android-pic`).

---

## 0. Bottom line

The split **is expressible**, and one half of it is already free:

* **game data at a fixed address** is not a new capability — the port already maps MEM1 at
  `COLO_BASE|0x80000000` and three mirrors around it (`host/main.c:221-245`), and a fixed
  `mmap(PROT_READ|PROT_WRITE)` was measured accepted on Android 14 at the port's 1 TiB base. A
  fixed-address RW window is the *easy* half.
* **game code in a `.so`** is where the work is, and it is **not** the "just add `-fPIC`" that it
  looks like. Measured (§9, E1–E4): with the objects the port produces today, `ld.lld -shared`
  *refuses* the link outright —
  `error: relocation R_AARCH64_ADR_PREL_PG_HI21 cannot be used against symbol 'g_retail'; recompile with -fPIC`
  — and adding `-fPIC` changes **nothing**, because `tools/befix.py` leaves every game data symbol
  `dso_local` (E2: byte-identical relocation lists). `-mcmodel=large` is refused too (E6).
* The reason is not a missing compiler flag, it is an address-model decision: the port's code today
  reaches its data through **PC-relative references to absolute symbols** (`syms_elf.ld`,
  `tools/link_macos.py:65-71`), which is only valid when the image sits at its link address. In a
  shared object that is exactly the thing that cannot be true.
* Therefore the change is **a change to how all 1,627 units are compiled**, not to one file: one
  codegen flag plus one `befix.py` policy (no `dso_local`), *or* a new IR pass that folds every game
  address into an immediate. Both were measured to produce a linkable `.so` (E4, E5). Both require
  that "decomp-owned data" get window addresses, which is the genuinely new piece of machinery.
* The **host→game** direction is *not* already indirected (§4): 8,508 functions are reached at link
  time as absolute symbols (`tools/link.py:297-303`, `tools/link_macos.py:132-163`), and that has to
  become one table built inside the `.so` (1 `dlsym` instead of 8,508 references).
* The **game→host** direction needs no change at all: `imports.s` is a jump through a slot table
  (`tools/link_macos.py:80-87`) and the slots can be filled from `dlsym` instead of from a linked
  array of the host's addresses.

Honest effort estimate for the loader + the split: **4–6 weeks of focused work**, of which steps 0–1
(a day and a half, §6) de-risk the rest. It is not the whole Android port — the
platform layer (SDL/Vulkan/audio/JNI, `docs/ANDROID-PORT-PLAN.md` P3–P7) is untouched by this
document and is a precondition for anything to appear on screen.

---

## 1. What the port does today, and which lines die

Three implementations exist; all three put code and data in **one image at a chosen address**.

| Host | Mechanism | Lines |
|---|---|---|
| Linux | a non-PIE executable, text segment at a fixed address | `tools/link.py:361` — `g++ -no-pie … -Wl,-Ttext-segment=0x20000000 …` |
| Windows | a non-ASLR executable at `0x20000000` | `tools/link.py:356-359` — `-Wl,--image-base=0x20000000 --disable-dynamicbase` |
| macOS arm64 | an ELF image at `COLO_BASE+0x20000000`, carried in `__COLO,__game`, mapped by the app | `tools/link_macos.py:74`, `host/macos.c:52-105` |

The macOS arm64 path is the one Android was going to copy, and the one the measured verdict kills:

```
tools/link_macos.py:31   BASE = 1 << 40 if ARM64 else 0     # COLO_BASE (host/colo.h)
tools/link_macos.py:74   LLD_FLAGS = ['--image-base=0x%X' % (BASE + 0x20000000), '-z','max-page-size=0x4000',
                                     '-z','norelro', '--build-id=none', …, '-e','colo_imp_tab']
tools/link_macos.py:88-94  elf_link(): ld.lld -o game.elf → one ET_EXEC image
tools/link_macos.py:179    -Wl,-sectcreate,__COLO,__game,game.elf      # the image rides in the executable
host/macos.c:62           getsectiondata(&_mh_execute_header, "__COLO", "__game", &size)
host/macos.c:78           mmap((void*)lo, hi-lo, PROT_READ|PROT_WRITE, MAP_PRIVATE|MAP_ANON, …)
host/macos.c:84-89        memcpy each PT_LOAD's filesz into place
host/macos.c:93-102       sys_icache_invalidate + mprotect(…, PROT_READ|PROT_EXEC)   ← refused on Android
host/macos.c:104          for (f = colo_game_init_array_start; f < …_end; f++) (*f)()
```

`host/macos.c:93-102` is the line that cannot exist on Android 10+ / targetSdk ≥ 29: an app may not
make memory executable that it mapped itself. The measured probe (Android 14, targetSdk 34) refused
all three candidate mechanisms — `memfd_create`+`mmap`+`mprotect(RX)`, an app-data file, and a
second mapping of a linker-loaded `.so` — with `EACCES`, while a fixed `mmap(RW)` for data was
accepted, *including at 1 TiB*. Same conclusion is already written down in
`docs/NATIVE-PORT.md:55-60` of the launcher repo.

**What is worth keeping, unchanged:**

* `host/colo.h:43-63` — the address model: guest `x` is `COLO_BASE|x`, a guest pointer is the low
  half of a host pointer (`G`, `GA`), and `GA` warns when a host address is handed to the game.
* `tools/befix.py:937-966`'s arm64 lowering — pointers widened on the way into registers, stored as
  big-endian 32-bit words in memory, every `inttoptr (i32 N)` becoming `COLO_BASE|N`
  (`tools/befix.py:999-1013`, `1132-1136`).
* `tools/link_macos.py:65-71` — every game data symbol pinned by name to `BASE + retail address`.
  The *values* stay; only the way code reaches them changes.
* `imports.s` (`tools/link_macos.py:80-87`) — a jump through a slot for every host function the game
  calls, `colo_imp_tab` filled at startup (`host/macos.c:91`).
* `colo_fn` / `colo_fntab` — retail code address → host function, used for every indirect call
  (`host/fn.c:42-70`, `tools/link.py:288-303`).

---

## 2. The address contract, and the two kinds of data

This is the part that decides the design, and it is easy to get wrong.

Guest pointers are **32-bit big-endian words in game memory** (`tools/befix.py:943-944`). Every
address that lands in game memory must therefore satisfy: *its high 32 bits are exactly
`COLO_BASE>>32`*, because the value is stored by truncation and rebuilt by `or i64, COLO_BASE`
(`tools/befix.py:1011`, `1133`, `1167`; `host/colo.h:49-60`). `GA()` exists to catch violations
(`host/main.c:334-338`: "host address %p handed to the game").

Consequence: **anything whose address the game can hold must live inside the `COLO_BASE` window** —
including data the *decomp* owns, not just the DOL's. Today that is true by construction, because
the whole image (text *and* data) is one mapping inside the window.

The data has two provenances, and they behave completely differently:

| | where the bytes come from | how many | notes |
|---|---|---|---|
| **retail data** | the player's disc at run time (`host/main.c:47-80`: DOL sections into MEM1) | 5,864 global + 1,001 local `object` symbols, of which 5,746 are `lbl_800xxxxx`; addresses `0x800034ac`–`0x8047e734` | never allocated by the link: `befix.py:303-311` turns each into an `external` reference and `syms_elf.ld` gives it an absolute value |
| **decomp-owned ("leftover") data** | the image itself: string literals, private constants, statics with no retail counterpart, the `colo_fixups` tables | `report['leftover']` per unit (`tools/befix.py:319`); one entry per private constant, e.g. `@.str`, `@.str.1` in a two-literal unit | this is the part that has addresses *assigned by the linker*, and the part the split has to relocate into the window |

`tools/befix.py:287-342` is where the two are separated, and it already knows the difference:
retail globals become `external` (`:304-311`), everything else is re-emitted big-endian in place
(`:312-342`), with pointer slots recorded for a startup fixup (`:331-334`, table emitted at
`:720-731`).

That split is why the data half of this design is nearly free: **the linked image's data segments
contain leftover data only.** Retail data is not in the image at all (it is `ABS`, unallocated), and
MEM1's contents come from the disc. So "the data blob" is the image's non-`PF_X` content, and it is
small compared with the 24 MiB of MEM1.

Sizes, from `config/GC6E01/symbols.txt` (15,468 symbols): game text spans
`0x80003100`–`0x80266320` (≈2.36 MB, 8,508 global functions), retail data spans
`0x800034ac`–`0x8047e734` (≈4.5 MB across `.sdata2` 2,189 / `.sbss` 1,812 / `.data` 1,386 /
`.rodata` 756 / `.bss` 395 / `.sdata` 229 symbols).

---

## 3. (a) Can the game's code objects be built PIC so they can live in a `.so`?

**Yes — but not by adding a flag, and the change touches all 1,627 units.**

Today's object pipeline (`tools/cc_unit.py`):

```
:17   LOWER  = ['--target=x86_64-linux-gnux32', '-fno-pic', '-O2', …]           # the x86 desktop path
:20   LOWER  = ['--target=arm64-apple-macos11.0-elf', '-fno-pic', '-O2', …]    # macOS arm64
:26-28 Android: --target=aarch64-linux-android26, '-fno-pic', '-O2', …
      # "Same object format as the Apple arm64 target … -fno-pic matches the desktop image:
      #  the port lays its own image out and relocates it itself."          (cc_unit.py:22-25)
```

and `-fno-pic` is also in `GAME_CFLAGS` for the front-end (`tools/cflags.py:55`), which is what marks
the IR's globals `dso_local`.

Measured, on a unit put through the **real** `befix.py --arm64` (E2, §9): the post-befix IR contains

```
@g_retail     = external dso_local global i32, align 4
@lbl_80010000 = external dso_local global i32, align 4
@colo.u.s_local = external global i32, align 4
```

and `-fno-pic` and `-fPIC` compile it to **the same 25 relocations** — 6 × `ADR_PREL_PG_HI21`, 3 × `LDST32_ABS_LO12_NC`, 3 × `ADD_ABS_LO12_NC`,
4 × `ABS64`, 1 × `ADR_GOT_PAGE`, 1 × `LD64_GOT_LO12_NC`, 1 × `CALL26`, 6 × `PREL32` — because
`dso_local` means "this symbol is in my own module, address it directly" and PIC codegen honours it.

So what happens at `ld.lld -shared` (E3, verbatim):

```
ld.lld: error: relocation R_AARCH64_ADR_PREL_PG_HI21 cannot be used against symbol 'g_retail'; recompile with -fPIC
>>> defined in syms_elf.ld:1
>>> referenced by u.c
>>>               u.nopic.o:(read_g)
ld.lld: error: relocation R_AARCH64_ABS64 cannot be used against local symbol; recompile with -fPIC
>>> referenced by u.c
>>>               u.nopic.o:(colo.fx.u.0)
… exit 1
```

Two independent refusals:

1. **PC-relative reference to an absolute symbol.** `syms_elf.ld` defines `g_retail = 0x…` as `SHN_ABS`
   (`tools/link_macos.py:65-71`, fed by `tools/link.py:269-277`). `adrp/add` against it encodes
   `S - P` at link time; once the object is loaded at `base+delta`, the computed address is
   `S + delta`. Wrong by the load delta — so lld refuses rather than mislink. (Same for
   `-mcmodel=large`'s `MOVW_UABS_G0..G3`, E6.)
2. **`ABS64` against a local symbol in a read-only section.** That is `colo_fixups`: two pointer
   entries per leftover table (`befix.py:725-727`), pointing at `.str`/`s_names`. In `-shared` they
   become dynamic `R_AARCH64_RELATIVE`, which needs a writable section; while the table sits in
   `.rodata` lld refuses.

What does work, measured:

* **Route A — immediates.** IR that reads its data through `inttoptr (i64 COLO_BASE|addr)`, which is
  what `befix.py:1001/1011/1133` already emits for `inttoptr (i32 N)` constants, produces **zero
  `.text` relocations** (E5: only `PREL32` in `.eh_frame` remains). Position independent by
  construction, no GOT, no loader relocation, no dependence on `SHN_ABS` behaviour.
* **Route B — drop `dso_local`, keep `-fPIC`.** Stripping `dso_local` from the post-befix IR and
  compiling `-fPIC` turns all six retail-data references into `ADR_GOT_PAGE` + `LD64_GOT_LO12_NC`,
  and the `.so` links (`exit 0`), with the linker resolving the GOT as an **absolute** value:
  `R_AARCH64_GLOB_DAT  0001000080300000  g_retail` (E4). `GLOB_DAT` means "store `S`"; `S` is
  absolute, so the load address does not enter into it — this is the one mechanism by which an
  `SHN_ABS` symbol is legitimately reachable from a shared object.

**What that costs, in numbers.** 1,627 units (1,582 from the DOL, 45 from RELs — `tools/units.py`
over `tools/decomp_manifest.json.gz`), of which 1,623 are C and 4 C++. The change is mechanical and
uniform (no per-unit edits), but:

* Route B is **one flag** (`cc_unit.py:26-28`, `-fno-pic` → `-fPIC`) plus **one policy line** in
  `befix.py` (do not emit `dso_local` for game symbols; `fix_global` at `:287-342` and
  `arm64()`'s use lists). It invalidates the **object-stage cache for all 1,627 units**
  (`cc_unit.py:50` keys on `*LOWER, *ASSEMBLE`) but **not the IR stage** (`cc_unit.py:106` keys on
  preprocessed source + flags), so the expensive half (front end + `befix`) is reused.
* Route A is a new `befix.py` pass: rewrite every *use* of a game-visible data symbol into a folded
  `inttoptr` constant, which means touching loads, stores, GEPs, calls, `memcpy` arguments and
  atomics — the same places the byte-swap pass already visits (`befix.py:466-573`). It invalidates
  **both caches for all 1,627 units**, i.e. a full rebuild plus a full validation pass. This is the
  option that gets the cleanest object file and the most work.
* Either way, one unit that miscompiles is a crash ten minutes into the game, not a build error.
  Budget the validation, not just the diff.

There is one more wrinkle in Route B that no flag fixes: **local symbols are never reached through
the GOT.** `@.str`, `@.str.1` and the compiler's own `.Lswitch.table.*` are `private`, so they stay
PC-relative (`adrp x8, .Lswitch.table.jt`, E7). That is fine *as long as they stay inside the `.so`*
— but §5 shows why some of them cannot.

---

## 4. (b) Does the port already indirect every entry into game code?

Split the question three ways. The answers differ.

**1. game code → game code, direct call: no indirection, and none needed.**
`call i32 @fn_800xxxxx` stays a direct call and becomes `bl` inside the `.so` — PC-relative within
one shared object, valid at any load address. 0 call sites need changing.

**2. game code → game code, indirect call: already fully indirected.**
`tools/befix.py:562-571` rewrites *every* indirect call:

```
:569   out.append(f'{ind}{r} = call ptr @colo_fn(ptr {callee})')
```

(only inline-asm calls are skipped, `:566`), and `@colo_fn` is the retail-address→host-function
lookup in `host/fn.c:42-70`. Verified on real post-befix IR (E2): the indirect call in the test unit
appears as `%colo.35 = call ptr @colo_fn(ptr %3)`. This direction is *the reason the split can work
at all*: the game never branches to a raw address, it asks `colo_fn`.

**3. host code → game code: not indirected. This is the work.**

| host → game reference | count | where |
|---|---|---|
| generated function table `colo_fntab` | **8,508** entries (one per global function in `symbols.txt`; `colo_fntab_n` printed at link time, `tools/link.py:367`) | `tools/link.py:288-303` |
| `extern void F_%08X(void) __asm__("name")` per entry | 8,508 | `tools/link.py:300` |
| macOS absolute-jump stub per exported function | 8,508 × 5 instructions (`movz/movk/movk/br`) ≈ 166 KB of `.text` | `tools/link_macos.py:155-163` |
| runtime "un-stub" pass that decodes them again | 8,508 iterations per boot | `host/fn.c:27-36` |
| hand-written game symbols in host sources | 18 distinct names, 22 occurrences (`fn_800AB4FC`, `fn_801081F8`, …) | e.g. `host/online.c:75`, `host/saveanywhere.c:175,261`, `host/pad.cpp:718` |
| `--wrap=` names the host redefines | 32 | `tools/link.py:333-334` |
| game *data* symbols named by host sources | 9 occurrences | `host/gsthread.c`, `host/hdtext.c`, `host/presence.c`, `host/saveanywhere.c`, `host/thp.c` |

So the honest answer is: **no, only the indirect path is uniform; the host→game path is 8,508
link-time absolute references plus ~60 named ones.** In the `.so` design all 8,508 collapse into
one object: compile `fntab.c` (`link.py:297-303`) *into the `.so`*, where `{0x800xxxxx, F_800xxxxx}`
is an ordinary intra-object reference, and have the host `dlsym("colo_fntab")` once. The 18 named
functions become 18 `dlsym` calls (or are reached through the same table by address — the host
already has `colo_call`, `host/colo.h:141-146`), and the 32 `--wrap` names keep working because the
wrap is done by `objcopy --redefine-sym` on the *objects* (`tools/link_macos.py:52-63`), before
either link. The `game_exports.s` stub farm (`link_macos.py:132-163`) and `colo_fntab_resolve`
(`fn.c:27-36`) disappear entirely — 166 KB of stubs and 8,508 decode iterations saved.

---

## 5. (c) What survives in the data window, and what still breaks

**The invariant that makes this cheap: the window is mapped at exactly the address the data was
linked at.** If that holds, **no relocation in the data needs applying at load time** — not one.
Every absolute value baked into the blob (pointer slots, the fixup table, string addresses) is
already the right number, because "link address" *is* "runtime address". There is no relocation
table for the blob and no relocation processing in the loader (`host/android.c` copies bytes and
nothing else).

That also means: **the window's address is part of the ABI.** If the mapping cannot be had at
`COLO_BASE+…`, the blob is worthless — every baked address would be off by the delta with no way to
fix it. Hence `MAP_FIXED_NOREPLACE` and a hard `afatal` in the skeleton, never a fallback.

What still breaks, in the order it will bite:

1. **PC-relative references from code to window data** — measured, refused by lld (§3). Fixed by
   Route A (immediate) or Route B (`GOT` + `GLOB_DAT` absolute).
2. **Decomp-owned data that would end up inside the `.so`.** If `s_names`/`s_hooks`/`"a"` are linked
   into the `.so`, their addresses are `so_base + offset` — 48-bit-ish and different every run — and
   the first time one is stored in a 32-bit guest slot it truncates to noise. Measured (E4):
   `R_AARCH64_GLOB_DAT 0000000000030908 s_hooks` — a section-relative value, i.e. exactly the
   failure. So the *whole* leftover-data set has to be given window addresses, which today it gets
   only by accident of living in the same image. This is the genuinely new machinery, and it is why
   this is weeks and not days: `syms_elf.ld` gains entries for every leftover global and every
   named private constant, which requires an address-assignment pass (see §6, step 3).
3. **Compiler-synthesised tables in `.rodata`** — `adrp x8, .Lswitch.table.jt` (E7) and constant
   pools `.rodata.cst8`. These are *local* labels with no IR-level symbol, so they can neither be
   given a window address in the script nor be reached through the GOT. They must therefore stay in
   the `.so`. `-fno-jump-tables` removes switch tables (measured: the `adrp` disappears), at a code
   size/speed cost; constant pools are unavoidable and are harmless **provided no address of one is
   ever stored in guest memory** (they are compiler-managed values, so in practice this holds).
   Practical rule: put befix-hoisted objects in their own section (`.colo_data`), so `.rodata`
   keeps only compiler-private material.
4. **`.bss` in the window.** A `PT_LOAD` with `memsz > filesz` cannot be carried by a byte blob; the
   anonymous mapping is already zero, which is what `host/macos.c:78-89` relies on today. The
   skeleton does the same (`mmap(PROT_READ|PROT_WRITE, MAP_ANONYMOUS)` then `pread` only `filesz`).
   `main.c:66` also explicitly zeroes words outside a DOL section — same requirement, unchanged.
5. **64-bit host pointers in 32-bit guest slots.** The fixup mechanism already writes
   `(u32)(uintptr_t)target` big-endian into the slot (`host/main.c:316-322`), which is only
   meaningful if `target`'s high half is `COLO_BASE>>32` — true for window data, false for anything
   in the `.so`. `GA()`/`colo_ga_outside` (`host/colo.h:56-60`, `host/main.c:334-338`) is the
   existing detector, and it should be made fatal (or counted) for the first bring-up runs; it
   converts "mystery corruption" into "N warnings naming the code that did it".
6. **The fixup table's own section.** If it stays in a `.so` it needs a writable output section
   (`R_AARCH64_RELATIVE`) — measured: `ld.lld` refuses `ABS64` against a local symbol in `.rodata`
   and accepts it once the section is writable (E4). If it moves to the blob (recommended: its
   `slot`/`target` fields are window addresses, `host/main.c:319-322` reads them fine), it needs no
   relocation at all and the read-only part of the blob stays read-only.
7. **`__start_colo_fixups` / `__stop_colo_fixups` / `__init_array_start`.** These are section
   boundaries of the *image*, read by host code (`host/main.c:310-311`, `host/macos.c:48,104`).
   Measured (E8): lld *does* define them for a `.so`, as `GLOBAL PROTECTED`, but only when something
   in the link references them. Simplest correct answer: a 15-line `colo_android_boot.c` compiled
   into the `.so` that walks the fixups and the constructor list and exports `colo_android_init()`;
   the host then needs one symbol instead of fragile section symbols. The skeleton calls exactly that.
8. **MEM1's aliases.** `host/main.c:221-236` maps MEM1 at `COLO_BASE+0x80000000`,
   `COLO_BASE+0xC0000000`, `COLO_BASE+0x00010000` and three mirrors, all as views of one `memfd`.
   `MAP_ANONYMOUS` cannot alias, so Android needs `memfd_create` (the wrapper is
   already in `host/colo.h:26-29`, and Android is `__linux__` for that header — verified: `colo.h`
   compiles as-is for `aarch64-linux-android26`) with a `syscall(SYS_memfd_create)` fallback below
   API 30. The skeleton maps MEM1 as a single anonymous range and says so.

Nothing in this list needs the image's *code* to be at a fixed address, which is the point.

---

## 6. (d) The smallest sequence of build changes that produces "code .so + data blob"

Ordered so that each step can be validated before the next. Line counts are estimates of the diff,
not of the investigation.

**Step 0 — one more probe, before any of it (0.5 day).**
Two mechanisms were *not* covered by the measured probe, and either could make the whole split
unnecessary: (i) `execve` an `ET_EXEC` placed in `lib/arm64-v8a/` (installed 0755, file-backed, in
the APK's lib dir rather than app data); (ii) `dlopen` with `RTLD_NOW` a `.so` whose `p_vaddr` is
`0x20000000` and see whether `linker64` ever honours a preferred base. If (i) works, keep
`host/macos.c`'s shape and delete this document. Cost: 30 minutes, same harness as
`tools/android-exec-probe`.

**Step 1 — `host/android.c` against a dummy `.so` (1 day).**
Ship the skeleton with the port checkout; add `tools/link_android.py` that builds a 3-file stub `.so`
exporting `colo_imp_tab/n/names`, `colo_android_init`, `colo_game_main` whose body logs and returns.
Proves on-device: fixed RW window at `COLO_BASE`, `dlopen` from `nativeLibraryDir`, `dlsym` import
filling, and that `--export-dynamic` on the host `.so` makes `colo_log` visible to
`dlsym(RTLD_DEFAULT)` (`tools/link.py:361` already uses `-rdynamic` for the Linux executable).

**Step 2 — the code/data split at the *image* level (3–5 days).**
Keep the image link exactly as it is (`tools/link_macos.py:88-112`), then add
`tools/split_image.py` (~120 lines): read `game.elf`, emit **text** (`PF_X`) as a `.so` input and
**data** (non-`PF_X`) as `game.dat` with the `ColoBlobHdr`/`ColoBlobSeg` header the skeleton parses
(`host/android.c`, `COLO_BLOB_MAGIC`). This step *does not yet produce a loadable `.so`* (the relocs
of §3 remain); it exists so the blob, the header, the loader and the window mapping can be tested
against the real image before the compiler work lands.

**Step 3 — assign window addresses to decomp-owned data (1–2 weeks).**
The new machinery. Choose one:
* *Route B (recommended first):* `befix.py` stops emitting `dso_local`; the image link's `-Map`
  output gives every leftover symbol an address; those addresses go into `syms_elf.ld` as
  `SHN_ABS`; `cc_unit.py:26-28` gets `-fPIC`; the fixup table moves to a writable section; `.so`
  link succeeds (measured shape: E4).
* *Route A (end state if GOT/`SHN_ABS` misbehaves at load):* a new `befix.py` pass folds every game
  data address into `inttoptr (i64 …)`; zero relocations (measured: E5); a full rebuild and a
  longer validation.
Bootstrap hazard to design for now, not later: the leftover addresses come from a link that
includes the data, while the `.so` link includes only code — so pin the image layout with an
explicit linker script (fixed `.text`/`.rodata`/`.data` starts, as `syms_elf.ld` already does for
symbols) or the addresses shift when code size changes and step 3 has to run twice per build.
`tools/link_macos.py:96-112` already shows the two-pass pattern this fits into.

**Step 4 — the host→game direction (3–4 days).**
Compile `fntab.c` and the new `colo_android_boot.c` into the `.so`; delete `game_exports.s`
(`link_macos.py:132-163`) and `colo_fntab_resolve` (`host/fn.c:27-36`); replace the 18 hand-written
`extern` game symbols with `dlsym` (or `colo_call`); export `colo_fntab`, `colo_fntab_n`,
`colo_android_init`, `colo_game_main`.

**Step 5 — the import name table (0.5 day).**
`imports_s()` (`link_macos.py:80-87`) gains a parallel `.quad` array of name strings and
`colo_imp_n`; the host resolves each name with `dlsym(RTLD_DEFAULT)` then `dlsym(handle)` — host
definitions first, which is what the weaken pass arranges on the desktop
(`link_macos.py:40-50`). This is the only new ABI the skeleton assumes.

**Step 6 — Android platform layer (out of scope here).**
`docs/ANDROID-PORT-PLAN.md` P3–P7: SDL2/Vulkan for `arm64-v8a`, `ANativeWindow`, JNI entry,
`host/macos.c:108-213`'s arm64 context switch extracted for bionic (which has no `ucontext`,
`host/gsthread.c:19-27`), input, audio, save paths.

**Total for steps 1–5: 3–5 weeks of work, 4–6 with the validation the last step needs.** The
non-negotiable ordering is 2 → 3: without step 2's blob nobody can tell whether a failed boot is the
loader or the compiler.

---

## 7. The skeleton: `host/android.c`

What it does, in the order a real load needs it:

1. `dlopen("<nativeLibraryDir>/libcolo_game.so", RTLD_NOW|RTLD_LOCAL)` — the code, mapped executable
   by `linker64` because it is a real `ET_DYN` from `lib/arm64-v8a/`, not by us.
2. `dlsym` for `colo_imp_tab`, `colo_imp_n`, `colo_imp_names`, `colo_android_init`,
   `colo_game_main`; any missing → `afatal` with the name.
3. Fill the import slots from the name table (`dlsym(RTLD_DEFAULT)` → `dlsym(handle)`), counting
   unresolved names and failing with the first one rather than jumping through a null slot.
4. `mmap` the data window: reserve `[lo,hi)` `PROT_NONE|MAP_FIXED_NOREPLACE`, then per segment map
   `memsz` anonymous RW at `vaddr`, `pread` `filesz`, and narrow read-only segments to `PROT_READ`
   — **refusing any segment with `PROT_EXEC`** ("the split is broken"), which is the whole point.
5. Map MEM1 at `COLO_BASE+0x80000000` (single view; the aliases need one `memfd`, and the file says
   so).
6. `colo_android_init()` — the `.so`'s own fixups + constructors, which is where
   `colo_apply_fixups` (`host/main.c:313-331`) and `host/macos.c:104`'s constructor walk move to.
7. `colo_game_main(0, NULL)`.

Deliberately absent, with the reason in-line: MEM1's mirrors, `colo_low_alloc`
(`host/colo.h:82-84`), the disc, logging beyond `__android_log_write`, and the JNI surface. It is
291 lines, and it is a *shape*, not a port.

Verified build (NDK r29 = `29.0.14206865`, clang 21.0.0, target `aarch64-linux-android26`):

```
$ NDK=/home/deck/android/sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64
$ $NDK/bin/clang --target=aarch64-linux-android26 -std=gnu11 -O2 -Wall -Wextra -I host \
      -c host/android.c -o build/android-skel/android.o
EXIT_OBJ=0
$ $NDK/bin/clang --target=aarch64-linux-android26 -shared -o build/android-skel/libcolo_android.so \
      build/android-skel/android.o -llog -ldl
EXIT_SO=0
$ $NDK/bin/llvm-readelf -h build/android-skel/android.o | grep -E 'Class|Machine'
  Class:  ELF64
  Machine: AArch64
```

`-Wall -Wextra` clean. `host/android.c` does **not** include `host/colo.h`, on purpose: `colo.h:43-47`
defines `COLO_BASE` as `0` off Apple (`#if defined(__APPLE__) && defined(__aarch64__)`), and the
Android branch (`#elif defined(__ANDROID__) && defined(__aarch64__)`, value `0x100000000`) is part
of step 3 (§6), not something a skeleton should fake by redefining a macro from `colo.h`. For the
record, `colo.h` itself *does* compile unmodified for `aarch64-linux-android26` (exit 0) — it takes
the `__linux__` branch at `colo.h:20`, which is correct for bionic except that `memfd_create`
(`colo.h:29`) has an API 30 floor.

Never executed. Not linked into any APK. No device has seen it.

---

## 8. Adversarial summary: what could still sink this

1. **`SHN_ABS` + `GLOB_DAT` at load time (Route B).** Measured at *link* time only (E4): the GOT is
   `R_AARCH64_GLOB_DAT` with the absolute value. Whether `/system/bin/linker64` in an app process
   handles a `GLOB_DAT` relocation against an `SHN_ABS` symbol as plain `S` is a loader-behaviour
   question I have not run. It is standard, but "standard" is what the W^X assumption was too.
   Route A (immediates) does not depend on it — that is the fallback.
2. **Leftover data addresses are already assigned by the linker and consumed by `befix.py`'s
   fixups.** Making them explicit is a change in `symbols.py`/`link.py`/`befix.py` at once; a
   half-done version produces a game that boots and corrupts memory after the first menu
   (`host/main.c:330` reports the fixup count — a number to compare against the desktop build at
   every bring-up).
3. **`.rodata` duality.** If any string that lives in the `.so` is also pointed at from game memory,
   pointer identity breaks (`strcmp` still works, `p == "literal"` stops). The port has a detector
   (`GA`), not a proof. Instrument `colo_ga_outside` to fail loudly and run the title screen, a
   battle and a save before believing the split is complete.
4. **`COLO_BASE = 1 TiB`.** Kept in this design because it was *measured* accepted on the target
   device, but 1 TiB needs a ≥41-bit user VA; `docs/ANDROID-PORT-PLAN.md` §G notes most arm64
   Android kernels ship 39-bit. 4 GiB (`0x100000000`) fits every candidate and satisfies the
   "multiple of 4 GiB" rule the truncation in `host/colo.h:49-60` depends on. Move it in one commit
   across `colo.h:43-47`, `befix.py:960`, and the image link base, and re-run the fixed-mmap probe
   at the new value.
5. **1,627 units of validation.** The compile change is one line; the *confidence* is 1,627 units ×
   one runtime path each. The port's unit cache (`tools/unit_cache.py`, keyed at `cc_unit.py:50,106`)
   makes rebuilds cheap and miscompiles invisible — the only real test is playing the game.
6. **`va_list`.** `befix.py:1046-1059` hand-builds a variadic `va_list` for Apple's convention
   ("every argument in the overflow area", `gp_offset 48`, `fp_offset 176`) and
   `ARM64_VARIADIC` (`:963-966`) lists 22 functions. AAPCS64 on bionic uses the same register-save
   area *layout*, which is why this is expected to carry over — but it is expected, not measured,
   and a wrong `gp_offset` corrupts every `OSReport`/`sprintf` in the game.

---

## 9. Experiments (reproducible, on this machine)

Compiler: NDK r29 `29.0.14206865`, `clang 21.0.0`, `ld.lld 21.0.0`. Scratch directory:
`/home/deck/.hermes/cache/scratch/android-pic/`. Base used throughout: `COLO_BASE = 1<<40`.

| # | What | Result |
|---|---|---|
| E1 | `shapes.c` (extern data, extern function, function-pointer table, switch, string literal, static) compiled `-fno-pic` and `-fPIC`, `--target=aarch64-linux-android26 -O2 -S` then `-c` | `-fno-pic`: 16 `.text` relocs + 4 `ABS64` in `.data`; `-fPIC`: same 16 in `.text` but the two extern-data refs became `ADR_GOT_PAGE`/`LD64_GOT_LO12_NC`; `.data` unchanged |
| E2 | `u.c` through `clang --target=x86_64-linux-gnux32 -emit-llvm` → **real** `tools/befix.py --arm64` → `clang --target=aarch64-linux-android26` | post-befix IR: `@g_retail = external dso_local global i32`; `-fno-pic` and `-fPIC` produce **identical** 25-reloc sets (6 `ADR_PREL_PG_HI21`, 3 `ADD_ABS_LO12_NC`, 3 `LDST32_ABS_LO12_NC`, 4 `ABS64`, 1 `ADR_GOT_PAGE`, 1 `LD64_GOT_LO12_NC`, 1 `CALL26`, 6 `PREL32`); indirect call present as `%colo.35 = call ptr @colo_fn(ptr %3)`; fixup table `@colo.fx.u.0 = internal constant { ptr, ptr } … section "colo_fixups"` |
| E3 | `ld.lld -shared -o u.so u.o -T syms_elf.ld` (script defines `g_retail = 0x1000080300000`) | **fails**, exit 1: `relocation R_AARCH64_ADR_PREL_PG_HI21 cannot be used against symbol 'g_retail'; recompile with -fPIC` and `relocation R_AARCH64_ABS64 cannot be used against local symbol` (the fixup table) |
| E4 | same, after `sed 's/\bdso_local //g'` and `-fPIC`, with `.colo_fixups` placed in a writable output section | **links, exit 0**. Relocs: `R_AARCH64_GLOB_DAT 0001000080300000 g_retail` (absolute — correct), `GLOB_DAT 0001000080010000 lbl_80010000`, `GLOB_DAT 0000000000030908 s_hooks` (section-relative — the §5.2 failure), 4 × `R_AARCH64_RELATIVE`, `JUMP_SLOT colo_fn` |
| E5 | `*(volatile u32*)(0x1000000000000ull \| 0x80010000ull)`, `-fno-pic -O2` | **zero** `.text` relocations; only `PREL32` in `.eh_frame`. Confirms `befix.py:1001/1011/1133`'s constant addressing is already position independent |
| E6 | `-mcmodel=large -fno-pic`, and `-mcmodel=large -fPIC` | large+no-pic: `MOVW_UABS_G0..G3` relocs, and `ld.lld` refuses them against the script symbol; `-mcmodel=large -fPIC` does not compile for this target |
| E7 | dense `switch` at `-O2` | `adrp x8, .Lswitch.table.jt` + `.section .rodata` table — a compiler-private local table, unreachable through the GOT; `-fno-jump-tables` removes it |
| E8 | `ld.lld -shared` with a reference to `__start_colo_fixups`/`__stop_colo_fixups` | lld defines both, `GLOBAL PROTECTED`, exported (`readelf -s`), values around the section |
| E9 | segment alignment of the produced `.so` | default `p_align = 0x10000`; `-z max-page-size=0x4000` → `0x4000`. Either satisfies Android 15's 16 KB pages; 4 KB would not |
| E10 | `#include "colo.h"` for `aarch64-linux-android26` | compiles, exit 0 (takes the `__linux__` branch) |
| E11 | `host/android.c` | `-c` exit 0, `-shared … -llog -ldl` exit 0, `ELF64` / `AArch64` |

Counts quoted above: 1,627 units and 1,582/45 split from `tools/decomp_manifest.json.gz` through
`tools/units.py`'s filters; 15,468 symbols, 8,508 global functions, 5,864+1,001 data symbols, 5,746
`lbl_`, and the address ranges from `config/GC6E01/symbols.txt`.

---

## 10. What is *not* verified

* **Nothing here has run.** No device, no emulator, no booted game. E1–E11 are compile/link
  measurements and one post-befix IR inspection.
* **`SHN_ABS` `GLOB_DAT` under `linker64`** (§8.1) — link-time only.
* **The 1,627-unit build with either route** — no decomp mirror (`build/mirror`) on this machine, so
  the per-unit experiments used one synthetic unit shaped like a real one, run through the real
  `befix.py --arm64`.
* **`va_list` across Apple→bionic AAPCS64** (§8.6).
* **Whether `dlopen` from `nativeLibraryDir` plus a 1 TiB window co-exist** — each was measured
  separately, never in one process.
* **The port's whole platform layer on Android** — `docs/ANDROID-PORT-PLAN.md` P3–P7, untouched.
