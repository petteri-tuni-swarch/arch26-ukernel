package demo.core;

import demo.api.PluginInfo;
import demo.api.TextPlugin;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.OVERFLOW;

@Component
public class PluginManager {
    private static final Logger log = LoggerFactory.getLogger(PluginManager.class);

    private final Path directory = Path.of("plugins").toAbsolutePath().normalize();
    private final ConcurrentMap<String, RegisteredPlugin> plugins = new ConcurrentHashMap<>();
    // The initial scan finishes before the watcher thread takes over loading.
    private final Set<Path> loadedJars = new HashSet<>();
    private WatchService watcher;
    private Thread watcherThread;

    @PostConstruct
    void start() throws IOException {
        Files.createDirectories(directory);
        watcher = directory.getFileSystem().newWatchService();
        try {
            directory.register(watcher, ENTRY_CREATE);
            scan();
            watcherThread = new Thread(this::watch, "plugin-watcher");
            watcherThread.start();
        } catch (IOException | RuntimeException | Error failure) {
            stop();
            throw failure;
        }
    }

    private void scan() {
        try (var jars = Files.newDirectoryStream(directory, "*.jar")) {
            for (Path jar : jars) {
                load(jar);
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException failure) {
            log.warn("Could not scan {}", directory, failure);
        }
    }

    private void watch() {
        try {
            while (true) {
                WatchKey key = watcher.take();
                for (var event : key.pollEvents()) {
                    if (event.kind() == OVERFLOW) {
                        scan();
                    } else if (event.kind() == ENTRY_CREATE) {
                        load(directory.resolve((Path) event.context()));
                    }
                }
                if (!key.reset()) {
                    log.warn("Plugin directory is no longer watchable: {}", directory);
                    return;
                }
            }
        } catch (ClosedWatchServiceException ignored) {
            // Closing the watch service wakes the thread during shutdown.
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void load(Path jar) {
        if (!jar.toString().endsWith(".jar") || loadedJars.contains(jar) || !Files.isRegularFile(jar)) {
            return;
        }

        log.info("Detected plugin JAR {}", jar.getFileName());
        URLClassLoader loader = null;
        boolean registered = false;
        try {
            loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, TextPlugin.class.getClassLoader());
            var providers = ServiceLoader.load(TextPlugin.class, loader).iterator();
            if (!providers.hasNext()) {
                throw new IllegalArgumentException("No TextPlugin provider found");
            }
            TextPlugin plugin = providers.next();
            if (providers.hasNext() || plugin.getClass().getClassLoader() != loader) {
                throw new IllegalArgumentException("Expected exactly one provider from the plugin loader");
            }
            PluginInfo info = plugin.getInfo();
            if (info == null || info.id() == null || info.id().isBlank()) {
                throw new IllegalArgumentException("Missing plugin metadata or ID");
            }
            if (plugins.putIfAbsent(info.id(), new RegisteredPlugin(info, plugin, loader)) != null) {
                log.warn("Rejected {} because plugin ID {} is already registered", jar.getFileName(), info.id());
                return;
            }
            registered = true;
            loadedJars.add(jar);
            log.info("Registered plugin {} from {}", info.id(), jar.getFileName());
        } catch (Exception | ServiceConfigurationError | LinkageError failure) {
            // ServiceLoader can wrap errors thrown while constructing a provider.
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                if (cause instanceof ThreadDeath fatal) {
                    throw fatal;
                }
            }
            log.warn("Could not load plugin JAR {}", jar.getFileName(), failure);
        } finally {
            if (!registered && loader != null) {
                closeLoader(loader);
            }
        }
    }

    List<PluginInfo> list() {
        return plugins.values().stream()
                .map(RegisteredPlugin::info)
                .sorted(Comparator.comparing(PluginInfo::id))
                .toList();
    }

    RegisteredPlugin find(String id) {
        return plugins.get(id);
    }

    @PreDestroy
    void stop() {
        try {
            watcher.close();
        } catch (IOException failure) {
            log.warn("Could not close the plugin watch service", failure);
        }

        if (watcherThread != null) {
            boolean interrupted = false;
            while (watcherThread.isAlive()) {
                try {
                    watcherThread.join();
                } catch (InterruptedException failure) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        plugins.values().forEach(RegisteredPlugin::close);
    }

    private static void closeLoader(URLClassLoader loader) {
        try {
            loader.close();
        } catch (IOException failure) {
            log.warn("Could not close a plugin class loader", failure);
        }
    }

    record RegisteredPlugin(PluginInfo info, TextPlugin plugin, URLClassLoader loader) {
        synchronized String execute(String input) {
            return Objects.requireNonNull(plugin.process(input), "Plugin returned a null result");
        }

        synchronized void close() {
            closeLoader(loader);
        }
    }
}
