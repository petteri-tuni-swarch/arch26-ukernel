package demo.plugins.wordcount;

import demo.api.PluginInfo;
import demo.api.TextPlugin;

public class WordCountPlugin implements TextPlugin {
    @Override
    public PluginInfo getInfo() {
        return new PluginInfo("wordcount", "Word Count", "1.0.0",
                "Count whitespace-separated words.", "Plugin Demo");
    }

    @Override
    public String process(String text) {
        return text.isBlank() ? "0" : Integer.toString(text.strip().split("\\p{javaWhitespace}+").length);
    }
}
