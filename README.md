# Dynamic Plugin Architecture Demo

This Java application lets you add text transformations to a running Spring Boot host by installing ordinary JARs. The host serves two static pages and a generic REST API.

## Build and start

Use Linux, JDK 17 or newer, and Maven 3.6.3 or newer. Run these commands from the project root. The first command installs the shared API and its parent POM into your local Maven repository. Each subsequent command builds one plugin independently.

```sh
mvn -pl core -am clean install
mvn -pl extensions/uppercase clean package
mvn -pl extensions/reverse clean package
mvn -pl extensions/wordcount clean package
```

The host artifact is `core/target/application.jar`. Each plugin builds into its own `target/` directory. You can also build the entire reactor with `mvn clean verify`. Building never deploys a plugin.

## Two-terminal classroom demo

1. Start with an empty `plugins/` directory. Move any previously installed JARs out of it before starting. In terminal A, run:

   ```sh
   java -jar core/target/application.jar
   ```

   The host binds to loopback on port 8080 and creates `plugins/` relative to its working directory. Stop it with Ctrl+C.

2. Open [Text processing](http://localhost:8080/) and [Installed plugins](http://localhost:8080/plugins.html) in separate tabs. The first page disables Execute and the second shows an empty list.
3. In terminal B, from the project root, run:

   ```sh
   ./scripts/install-plugin.sh extensions/uppercase/target/plugin-uppercase-1.0.0.jar
   ```

   Terminal A logs the detected JAR and the registered plugin ID. Leave both tabs and the host running. The plugin should appear on both pages on the next poll, normally within about three seconds. Enter `Hello World`, choose **Uppercase**, and execute it. Expect `HELLO WORLD`.
4. In the same terminal B, install the other two plugins:

   ```sh
   ./scripts/install-plugin.sh extensions/reverse/target/plugin-reverse-1.0.0.jar
   ./scripts/install-plugin.sh extensions/wordcount/target/plugin-wordcount-1.0.0.jar
   ```

   Try **Reverse** with `Hello World` and expect `dlroW olleH`. Try **Word Count** and expect `2`, or `0` for blank input. Inspect the ID, name, version, description, and author for each plugin on the installed plugins page.
5. Build and deploy a student plugin as described below while terminal A is still running. Try it through the same browser tabs.

### Installation protocol

The installer copies a completed JAR to a unique `.part` file inside the runtime directory, then renames it to its final `.jar` name in that directory. It refuses to overwrite an existing destination. The watcher ignores staging files. Directly copying a large JAR to its final name can trigger discovery before the copy finishes. If a JAR failed to load, move it out of the directory and reinstall a corrected JAR using the script.

## REST smoke checks

Run these against the packaged host after installing Uppercase.

```sh
curl -i http://localhost:8080/api/plugins
curl -i -H 'Content-Type: application/json' -d '{"text":"Hello World"}' \
    http://localhost:8080/api/plugins/uppercase/execute
curl -i -H 'Content-Type: application/json' -d '{"text":""}' \
    http://localhost:8080/api/plugins/missing/execute
curl -i -H 'Content-Type: application/json' -d '{"text":null}' \
    http://localhost:8080/api/plugins/uppercase/execute
```

Expect a sorted metadata array (200), `{"result":"HELLO WORLD"}` (200), an unknown-plugin error (404), and an invalid-input error (400). An empty string is valid. If a plugin throws during execution, the host logs the details and sends a generic 500 response.

## Standalone student plugin

Create a separate Maven project with this `pom.xml`. Run the host build above first so Maven can resolve `demo:plugin-api:1.0.0` locally.

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>student</groupId>
    <artifactId>trim-plugin</artifactId>
    <version>1.0.0</version>
    <properties>
        <maven.compiler.release>17</maven.compiler.release>
    </properties>
    <dependencies>
        <dependency>
            <groupId>demo</groupId>
            <artifactId>plugin-api</artifactId>
            <version>1.0.0</version>
        </dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.14.1</version>
            </plugin>
        </plugins>
    </build>
</project>
```

Create `src/main/java/student/TrimPlugin.java`.

```java
package student;

import demo.api.PluginInfo;
import demo.api.TextPlugin;

public class TrimPlugin implements TextPlugin {
    public PluginInfo getInfo() {
        return new PluginInfo("trim", "Trim", "1.0.0",
                "Remove leading and trailing whitespace.", "Student");
    }

    public String process(String text) {
        return text.strip();
    }
}
```

Put `student.TrimPlugin` on its own line in `src/main/resources/META-INF/services/demo.api.TextPlugin`. Run `mvn clean package` in the student project, then run the demo's installer with the path to `target/trim-plugin-1.0.0.jar`.

For the exercise, implement a different transformation and choose a unique ID. Exchange JARs with another student and use the browser to verify each other's transformations with the original host process still running.

## Architecture and scope

- **Dependency inversion.** The controller and plugin manager work with `TextPlugin` and `PluginInfo`. Plugin implementations depend on the same small API JAR. Each plugin has its own `URLClassLoader`, with the shared API's class loader as parent so both sides use the same Java types.
- **Open–closed principle.** A new transformation requires a provider and a service registration file. The host's Java code and REST endpoints can stay as they are.
- **Independent deployment.** Maven packages each plugin as an ordinary JAR containing its own code and service registration. The executable host contains the shared API and Spring Boot dependencies. It discovers plugin implementation JARs from the deployment directory.
- **Runtime discovery.** The manager registers a `WatchService` before scanning files already present. It reacts to newly created JAR entries and rescans on overflow. `ServiceLoader` reads the provider registration and constructs the implementation. The manager calls `getInfo()` after construction, so metadata becomes available only after plugin code has run.
- **Registry and lifecycle.** The manager retains one instance and loader per accepted plugin and rejects duplicate IDs. Calls to the same instance are serialized. Spring shutdown stops the watcher and closes the class loaders. Closing a class loader releases its resources but does not by itself unload classes.

Plugins execute with the application's privileges. Install only trusted JARs. The demo has no authentication, sandboxing, dependency resolution, version negotiation, or hot replacement. Removing a file leaves its plugin registered until the host restarts.
