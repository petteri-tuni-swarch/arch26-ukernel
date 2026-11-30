package demo.plugins.uppercase;

import demo.api.PluginInfo;
import demo.api.TextPlugin;

import java.util.Locale;

public class UppercasePlugin implements TextPlugin {
    @Override
    public PluginInfo getInfo() {
        return new PluginInfo("uppercase", "Uppercase", "1.0.0",
                "Convert text to uppercase.", "Plugin Demo");
    }

    @Override
    public String process(String text) {
        return text.toUpperCase(Locale.ROOT);
    }
}
