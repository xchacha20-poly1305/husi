# Husi Code Style Guide

## Overview

**Readable > Useful > High performance but poorly readable.**

Truly readable code is more than just clear—it's understandable even without context (**contextless readability**).

---

## Coding Details

### Common Guidelines

* Use **English** for all comments.

* Stay **polite** in code comments. Avoid offensive language.

  * You can be grumpy, but express it with **decent wording**.

* Avoid **confusing abbreviations**.
  A reader unfamiliar with the abbreviation has to guess or grep; the few bytes saved are not worth the cognitive cost.

  **Bad:**

  ```go
  dl := &net.Dialer{}
  ```

  **Good:**

  ```go
  dialer := &net.Dialer{}
  ```

* **Redundant comments** are as useless as this sentence.

* Strive for **readability through naming**, not excessive comments.

* Use **constants** wherever possible.
  Magic literals hide intent and scatter duplicates across the codebase; a named constant is self-documenting and has exactly one place to update.

  **Exceptions** — inline literals are fine when the value is local and self-evident:
  * Layout-only dp values in Compose UI that no other component references (e.g. `Modifier.padding(16.dp)`).
  * Arbitrary delays with no domain meaning (e.g. a short animation debounce).

  **Bad:**

  ```go
  import (
      "net"

      N "github.com/sagernet/sing/common/network"
  )

  func dnsConn() (net.Conn, error) {
      return net.Dial(N.NetworkUDP, "8.8.8.8:53") // Google DNS
  }
  ```

  **Good:**

  ```go
  import (
      "net"

      N "github.com/sagernet/sing/common/network"
  )

  func dnsConn() (net.Conn, error) {
      const googleDNS = "8.8.8.8:53"
      return net.Dial(N.NetworkUDP, googleDNS)
  }
  ```

* Our style uses **names** to communicate meaning.

### Path Handling

* Do **not** build filesystem paths by string concatenation such as `base + "/child"` or `absolutePath + "/"`.
  String concatenation breaks on Windows (`\` vs `/`), mishandles trailing separators, and bypasses `File`'s normalization.

* Prefer `File.resolve(...)`, `File(parent, child)`, or equivalent path APIs when combining local paths.

* On Windows, we should use `/` instead of `\`.
  The Windows JVM returns `\` separators, but sing-box (the Go core) always expects `/`; `invariantPathString()` ensures the forward-slash form.

  **Bad:**

  ```kotlin
  val geoDir = repository.externalAssetsDir.absolutePath + "/geo"
  ruleSet.path = "$geoDir/$name.srs"
  ```

  **Good:**

  ```kotlin
  import fr.husi.ktx.invariantPathString

  val geoDir = repository.externalAssetsDir.resolve("geo")
  ruleSet.path = geoDir.resolve("$name.srs").invariantPathString()
  ```

---

### Go Guidelines

* Run `make fmt_go` and `make test_go` before committing.
* Write **unit tests** wherever possible.
* Make **documentation writing** a habit.

#### Prefer `set.Set[T]` over `map[T]bool` / `map[T]struct{}`

* Use `set.Set[T]` from `golang.org/x/exp/collection/set` instead of `map[T]bool` or `map[T]struct{}` when representing a set.
  A map-based set forces readers to infer intent from dummy values (`true` or `struct{}{}`) and invites verbose check-then-insert boilerplate, whereas `set.Set[T]` expresses set semantics directly.
* Initialize with `set.Of[T]()` (or `set.Of(items...)`), or `make(set.Set[T], capacity)` when pre-allocating a known capacity.
* Use `Insert`'s `bool` return value for deduplication (`if !seen.Insert(item)`), `Delete` for removal (which also returns whether the element existed), `Contains` for membership checks, and `All()` for iteration.
* When custom equality or hashing is needed (such as case-insensitive strings), use `*hashed.Set[T]` from `golang.org/x/exp/collection/hashed` (for example, `hashed.NewSet(caseinsensitive.Hasher())`).

**Bad:**

```go
allowed := make(map[string]bool, len(items))
for _, item := range items {
    allowed[item] = true
}
if allowed["deprecated"] {
    delete(allowed, "deprecated")
    warnForDeprecated()
}
if allowed["important"] {
	thisIsImportant()
}

seen := make(map[string]struct{})
for _, entry := range entries {
    if !allowed[entry] {
        continue
    }
    if _, exists := seen[entry]; exists {
        continue
    }
    seen[entry] = struct{}{}
    process(entry)
}

for item := range seen {
    report(item)
}
```

**Good:**

```go
import "golang.org/x/exp/collection/set"

allowed := set.Of(items...)
if allowed.Delete("deprecated") {
	warnForDeprecated()
}
if allowed.Contains("important") {
	thisIsImportant()
}

seen := set.Of[string]()
for _, entry := range entries {
    if !seen.Insert(entry) {
        continue
    }
    process(entry)
}

for item := range seen.All() {
    report(item)
}
```

---

### Java / Kotlin Guidelines

#### Import usage

* **Always use imports** instead of fully qualified names in code.
  Fully qualified names clutter the call site and make refactoring harder -- the IDE cannot collapse or auto-update them.
* The **only exception** is when referencing `R` classes from other packages (e.g., `com.google.android.material.R`).

**Bad:**

```kotlin
val density = androidx.compose.ui.platform.LocalDensity.current
androidx.compose.runtime.DisposableEffect(view) { /* ... */ }
```

**Good:**

```kotlin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.DisposableEffect

val density = LocalDensity.current
DisposableEffect(view) { /* ... */ }
```

#### Explicit backing fields for flows

* Prefer explicit backing fields for public read-only `StateFlow` or `SharedFlow` properties backed by mutable flows.
* This keeps the public type read-only while avoiding extra `_uiState` / `_uiEvent` properties.
  The `_foo` / `foo` naming dance leaks the mutable handle into the class's namespace; an explicit backing field scopes it to the property body, so nothing else in the class can accidentally mutate it.

**Good:**

```kotlin
val uiState: StateFlow<ScreenUiState>
    field = MutableStateFlow(ScreenUiState())

val uiEvent: SharedFlow<ScreenUiEvent>
    field = MutableSharedFlow<ScreenUiEvent>()

fun updateName(name: String) {
    uiState.update { it.copy(name = name) }
}
```

#### `forEach` vs `for` loops

* `forEach` is fluent, especially at the end of a chain.
  However, `forEach` cannot `break` or `return` from the enclosing function, so standalone iterations that may exit early should use `for`.

  ```kotlin
  strings.filter { it.isNotEmpty() }.forEach { println(it) }
  ```

* For standalone iterations, `for` loops are often more flexible:

  * Can use `break`
  * Can use `return` from enclosing function
  * Explicit variable names are clearer

  ```kotlin
  fun firstNonEmptyString(strings: List<String>): String? {
      for (string in strings) {
          if (string.isNotEmpty()) {
              return string
          }
      }
      return null
  }
  ```

#### Prefer `Duration` overloads

* Prefer `Duration` overloads over raw numeric time parameters (e.g., `Long` milliseconds) whenever available.
  A raw number leaves the unit implicit at the call site, whereas `Duration` makes the unit explicit and prevents unit-mismatch bugs.

  **Bad:**

  ```kotlin
  delay(1000L)
  ```

  **Good:**

  ```kotlin
  import kotlin.time.Duration.Companion.milliseconds

  delay(1000.milliseconds)
  ```

#### Name-based destructuring

* First-party Kotlin modules compile with `-Xname-based-destructuring=complete`: parentheses `(...)` match properties by name, and square brackets `[...]` match by position (`componentN()`).
* Use **name-based destructuring `(...)`** for `data class`es and named types, including `Map.Entry` and `IndexedValue` when binding their actual property names (`key`, `value`, `index`).
* Prefer the **short form** by default (`val (host, port) = ...`, `val [first, second] = ...`).
  Use the **explicit full form** (`(val alias = property) = ...`) when renaming a property, mixing `val`/`var`, or annotating explicit types.
  For single-property name-based destructuring, prefer the explicit full form (`(val port) = ...`, `{ (val value) -> ... }`) to preserve the name-based intent when the IDE suggests square brackets for the short form.
* Omit unused properties directly in name-based destructuring instead of using `_` placeholders, which are forbidden without renaming.
* Use **position-based destructuring `[...]`** for positional types (`Pair`, `Triple`, `List`, `MatchResult.Destructured`) and for `Map.Entry` or `IndexedValue` when binding custom variable names or ignoring a component by position.
* Prefer returning a **named `data class`** over `Pair` or `Triple` from multi-value helper functions so call sites can use name-based destructuring safely.

  **Bad:**

  ```kotlin
  fun splitAddress(address: String): Pair<String, String>? = TODO()

  val (host, port) = splitAddress(address) ?: return
  val (_, onlyPort) = splitAddress(address) ?: return
  for ((packageName, packageInfo) in cachedApps) { /* ... */ }
  for ((index, rule) in rules.withIndex()) { /* ... */ }
  ```

  **Good:**

  ```kotlin
  data class HostPort(val host: String, val port: String)

  fun splitAddress(address: String): HostPort? = TODO()

  val (host, port) = splitAddress(address) ?: return
  (val port) = splitAddress(address) ?: return
  (val dstIp = host, val dstPort = port) = splitAddress(address) ?: return

  for ((key, value) in jsonMap) { /* ... */ }
  jsonMap.filter { (val key) -> key.isNotEmpty() }
  for ([packageName, packageInfo] in cachedApps) { /* ... */ }
  for ([index, rule] in rules.withIndex()) { /* ... */ }
  styles.mapValues { [_, style] -> style.copy() }
  val [owner, repo] = repository.split('/', limit = 2)
  ```

#### Ignore unused returned value explicitly

Ignore them explicitly so the reader knows the purpose.

**Bad:**

```kotlin
runCatching { client.close() }
```

```go
import "os"

func remove() {
    os.Remove(path)
}
```

**Good:**

```kotlin
val _ = runCatching { client.close() }
```

```go
import "os"

func remove() {
    _ = os.Remove(path)
}
```

Exception: For go, it's unnecessary to ignore the clean error in `defer`.

```go
import "net"

func connect() {
    conn, err := net.Dial("tcp", "127.0.0.1:8080")
    if err != nil {
        panic(err)
    }
    defer conn.Close()
    // ...
}
```

---

### String Resources

* **Do not add duplicate string resources.**
  Before introducing a new `<string>` entry, search all `composeApp/src/*/composeResources/values/strings.xml` files (including `commonMain` and `jvmMain`) and reuse any existing resource whose text already fits.
* Prefer grouping related UI fields under a section header (such as a `PreferenceCategory`) and reusing generic labels (`http_host`, `tls_server_name`, `allow_insecure`, `certificate_authority`, `client_certificate`, `client_key`, etc.) rather than creating protocol-prefixed duplicates.
