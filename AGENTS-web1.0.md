# Dynamic Plugin Architecture Demo

## Objective

Implement a small, hands-on Java application for teaching plugin architecture to bachelor-level software engineering students. Demonstrate that independently compiled plugins can extend a running application without changing, recompiling or restarting the core application.

Prioritize simplicity, readability and architectural clarity over production-level completeness.

## Technical constraints

- Java 17 or newer; use a compatible stable Spring Boot release and pin its version.
- Use Maven with a multi-module project: shared API, Spring Boot host, and three independent plugin modules.
- Use Spring Boot Web for REST endpoints and static HTML, CSS and vanilla JavaScript for the browser interface. No frontend framework or external plugin framework.
- Keep the plugin API in a separate ordinary JAR. Plugins depend only on this API, not on Spring Boot, the host or other plugins.
- Only the host uses Spring Boot executable JAR repackaging. Plugin JARs must be ordinary JARs without bundled API classes.
- Do not put plugin implementation JARs on the host startup classpath or declare them as host Maven dependencies.
- Provide reproducible Maven commands and a Linux installation script.

## Architecture

```mermaid
flowchart TD
    UI[Two static web pages] --> REST[REST controller]
    REST --> PM[Plugin manager]
    PM --> API[Plugin API]
    PM --> Registry[Plugin registry]
    PM --> Watch[WatchService]
    PM --> Loader[URLClassLoader + ServiceLoader]
    Watch --> Dir[plugins directory]
    Loader --> Dir
    A[Uppercase plugin] -. implements .-> API
    B[Reverse plugin] -. implements .-> API
    C[Word count plugin] -. implements .-> API
```

### Plugin API

Use package `demo.api` and define these two public types in separate files:

```java
public record PluginInfo(
    String id,
    String name,
    String version,
    String description,
    String author
) {}
```

```java
public interface TextPlugin {
    PluginInfo getInfo();
    String process(String text);
}
```

Each plugin returns its own metadata through `getInfo()`. Use a unique, stable ID for registration. Keep metadata in Java code rather than introducing JSON parsing or configuration frameworks. Explain that this approach requires instantiation before metadata is available.

### Core application

Use package `demo.core`. Keep the Spring Boot entry point, REST controller and plugin management (`PluginManager`) separate. Manage the watcher and class loaders through Spring lifecycle callbacks.

The application must:

- Create the `plugins/` directory if it does not exist.
- Automatically discover JARs already present at startup.
- Monitor the directory on a background thread using `WatchService`.
- Automatically discover and register new plugin JARs while running, without a manual reload command.
- Create a separate `URLClassLoader` for each accepted JAR, using the shared API class loader as parent.
- Discover implementations using `ServiceLoader.load(TextPlugin.class, loader)`; never hardcode plugin implementation class names.
- Obtain plugin metadata by calling `getInfo()` and register plugins by ID in a thread-safe registry.
- Retain accepted class loaders for the lifetime of their registered plugins; close unused loaders and close retained loaders on application shutdown.
- Show useful log messages when a JAR is detected, a plugin is registered, or loading fails.

Register the directory watcher before the initial scan to avoid missing files added during startup. Make scanning and registration idempotent, including handling duplicate file events. Handle `OVERFLOW` by rescanning the directory and check whether the watch key remains valid.

For this teaching demo, assume plugins are trusted local code and each JAR provides exactly one `TextPlugin`. Reject duplicate plugin IDs without replacing existing plugins. Validate that metadata is non-null and that the ID is non-blank. Handle malformed JARs, provider configuration errors and ordinary plugin exceptions without terminating the application. Avoid swallowing fatal JVM errors.

### Safe plugin installation

A file creation event does not guarantee that copying has finished. Use a staging convention: copy a completed JAR into the plugin directory with a temporary suffix such as `.part`, then rename it to `.jar` within that directory. Provide an installation script that follows this convention and does not overwrite an existing JAR. Ignore non-JAR files. Document that direct copying of a large JAR to its final name is not the supported installation protocol; failed files can be removed and reinstalled.

### REST API

Expose exactly two functional REST endpoints through a generic controller:

| Method | Path | Behaviour |
| --- | --- | --- |
| GET | `/api/plugins` | Return a JSON array of PluginInfo records, sorted by name or ID. |
| POST | `/api/plugins/{id}/execute` | Accept JSON `{"text":"Hello World"}` and return JSON `{"result":"HELLO WORLD"}` for the uppercase plugin. |

Return HTTP 404 for unknown plugin IDs, 400 for invalid request bodies or null text, and 500 for plugin execution failures with a concise safe error message. Empty input is valid. Do not expose stack traces to clients. The controller must not reference concrete plugin implementations. Serialize calls to an individual plugin instance if necessary to avoid concurrent access to non-thread-safe plugins. Keep the registry accessible concurrently to the watcher and HTTP requests.

### Web interface

Serve two separate static HTML pages from Spring Boot, with simple navigation links between them. Use vanilla JavaScript and Fetch API to access the REST endpoints; no server-side templating or frontend build step.

**Page 1 — Text processing (`/` or `/index.html`)**

- Multiline text input.
- Dropdown populated from GET /api/plugins, using plugin names as labels and IDs as values.
- Execute button that calls POST /api/plugins/{id}/execute with the input text.
- Display the returned textual result on the same page without navigating away.
- Disable execution when no plugin is available or while a request is pending. Show readable errors.

**Page 2 — Installed plugins (`/plugins.html`)**

- List every registered plugin, showing its ID, name, version, description and author.
- Show an empty-state message when no plugins are available.

Both pages fetch the plugin list on initial load and poll approximately every three seconds. Preserve the selected plugin and text on refresh where possible. Avoid overlapping polling requests. Render plugin metadata and results as text using textContent, not innerHTML. Keep the interface minimal, responsive and accessible. No WebSockets, authentication or database; bind the demonstration server to localhost by default.

### Example plugins

Implement three independently buildable plugins in separate packages and source directories:

| ID | Behaviour |
| --- | --- |
| `uppercase` | Convert text to uppercase using `Locale.ROOT`. |
| `reverse` | Reverse the input text. |
| `wordcount` | Count whitespace-separated words; return `0` for blank input. |

Each plugin JAR must contain its own service registration file:

```text
META-INF/services/demo.api.TextPlugin
```

The file contains the fully qualified implementation class name, for example `demo.plugins.uppercase.UppercasePlugin`. Do not bundle the shared API classes into plugin JARs.

## Suggested project structure

```text
plugin-demo/
├── pom.xml                        # Maven parent/aggregator
├── api/
│   ├── pom.xml
│   └── src/main/java/demo/api/...
├── core/
│   ├── pom.xml
│   └── src/main/
│       ├── java/demo/core/...
│       └── resources/static/
│           ├── index.html
│           ├── plugins.html
│           ├── app.js
│           └── style.css
├── extensions/
│   ├── uppercase/
│   │   ├── pom.xml
│   │   └── src/main/
│   │       ├── java/...
│   │       └── resources/META-INF/services/demo.api.TextPlugin
│   ├── reverse/...
│   └── wordcount/...
├── scripts/install-plugin.sh
├── plugins/                       # Initially empty runtime directory
├── README.md
└── .gitignore
```

Use Maven coordinates and versions consistently. Provide commands equivalent to:

```bash
mvn -pl core -am clean install
mvn -pl extensions/uppercase clean package
java -jar core/target/application.jar
```

Configure the executable host artifact name accordingly. The first command installs the shared API into the local Maven repository; the second builds a plugin independently without rebuilding the host. Document commands for all three plugins and for a standalone student plugin using the installed API dependency. Build output must remain outside the watched directory. Building a plugin must not automatically install it. The installation script accepts a completed JAR path and uses the staging convention. Use TextPlugin.class.getClassLoader() as the parent of each plugin loader so that the shared API has the same class identity inside the Spring Boot executable JAR and the external plugin.

## Classroom demonstration

Document a reproducible browser and two-terminal workflow in README.md:

1. Build the API and Spring Boot host, then build the example plugins independently.
2. Start the host in terminal A with an empty runtime plugin directory.
3. Open http://localhost:8080/ and /plugins.html; observe the empty plugin list.
4. In terminal B, install the uppercase plugin JAR using the installation script.
5. Observe automatic registration in the host log and automatic appearance in both browser pages. Execute it on `Hello World` and verify `HELLO WORLD`.
6. Install reverse and wordcount while the same host process is running; execute both and inspect their metadata.
7. Build a new plugin using only the shared API dependency and install it without modifying, rebuilding or restarting the host.

Include a short student exercise: implement a new text transformation, package it with the service registration file, and exchange the JAR with another student. Explain dependency inversion, the open–closed principle, independent deployment and runtime discovery.

## Scope exclusions

Do not implement hot replacement, automatic removal, dependency resolution, version negotiation, sandboxing or a full plugin lifecycle framework. Removing a JAR does not unregister an already loaded plugin in this demo. A restart is required to apply removals. Explain that closing a class loader does not by itself unload classes, and that plugins execute with the application's privileges.

## Definition of done

- All source files, scripts and README are implemented; not just pseudocode.
- A clean Maven build succeeds, and each plugin can be built independently.
- The application starts with no plugins and stays responsive.
- Existing plugins are discovered at startup.
- New plugins are detected and registered automatically without restarting the application.
- All three example plugins return the expected results and expose metadata.
- Duplicate events and duplicate IDs do not cause duplicate registrations.
- Invalid JARs do not crash the host; valid plugins can still be installed afterward.
- Plugin JARs can be independently rebuilt and installed without rebuilding the core.
- The application shuts down cleanly, including watcher and class loader cleanup.
- Both web pages work, display empty states, and automatically reflect new registrations without browser refresh.
- REST smoke tests verify metadata, successful execution, unknown IDs and invalid input. Test the actual packaged Spring Boot executable JAR, not only Maven development execution.
- Verify that the host has no concrete plugin dependencies and plugin JARs contain no shared API classes.
- README explains the roles of WatchService, URLClassLoader, ServiceLoader and the shared API, including the staging convention and trust limitations.

## Instructions for Codex

Inspect the repository first and preserve unrelated existing work. Implement the simplest complete solution that meets the requirements. Use short, readable methods and comments only where they clarify architectural decisions. Avoid unnecessary abstractions. Run the build and perform the relevant smoke tests, including automatic loading into an already running process. Report the commands executed, test results and any remaining limitations. Do not claim tests passed unless actually executed.
