package demo.plugins.reverse;

import demo.api.PluginInfo;
import demo.api.TextPlugin;

public class ReversePlugin implements TextPlugin {
    @Override
    public PluginInfo getInfo() {
        return new PluginInfo("reverse", "Reverse", "1.0.0",
                "Reverse the input text.", "Plugin Demo");
    }

    @Override
    public String process(String text) {
        return new StringBuilder(text).reverse().toString();
    }
}
