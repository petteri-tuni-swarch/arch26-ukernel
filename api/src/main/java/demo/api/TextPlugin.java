package demo.api;

public interface TextPlugin {
    PluginInfo getInfo();
    String process(String text);
}
