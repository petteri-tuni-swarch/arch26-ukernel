package demo.core;

import demo.api.PluginInfo;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/plugins")
public class PluginController {
    private static final Logger log = LoggerFactory.getLogger(PluginController.class);
    private final PluginManager manager;

    public PluginController(PluginManager manager) {
        this.manager = manager;
    }

    @GetMapping
    public List<PluginInfo> list() {
        return manager.list();
    }

    @PostMapping("/{id}/execute")
    public ResponseEntity<?> execute(@PathVariable String id, @RequestBody Input input) {
        if (input.text() == null || !input.text().isTextual()) {
            return invalidInput();
        }
        var plugin = manager.find(id);
        if (plugin == null) {
            return ResponseEntity.status(404).body(new ErrorMessage("Unknown plugin."));
        }
        try {
            return ResponseEntity.ok(new Output(plugin.execute(input.text().textValue())));
        } catch (Exception | LinkageError failure) {
            log.warn("Plugin {} failed during execution", id, failure);
            return ResponseEntity.internalServerError().body(new ErrorMessage("Plugin execution failed."));
        }
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorMessage> invalidInput() {
        return ResponseEntity.badRequest().body(new ErrorMessage("Provide a JSON object with a text string."));
    }

    public record Input(JsonNode text) {}
    public record Output(String result) {}
    public record ErrorMessage(String error) {}
}
