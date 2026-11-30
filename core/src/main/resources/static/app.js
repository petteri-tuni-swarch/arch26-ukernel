const form = document.querySelector("#processor");
const select = document.querySelector("#plugin");
const execute = document.querySelector("#execute");
const list = document.querySelector("#plugin-list");
const status = document.querySelector("#plugin-status");
let executing = false;
let previousPlugins;

function updateControls() {
    select.disabled = !select.value;
    execute.disabled = !select.value || executing;
}

function renderPlugins(plugins) {
    if (form) {
        const selected = select.value;
        select.replaceChildren(...plugins.map(plugin => new Option(plugin.name, plugin.id)));
        if (plugins.length === 0) {
            select.add(new Option("No plugins available", ""));
        }
        if (plugins.some(plugin => plugin.id === selected)) {
            select.value = selected;
        }
        updateControls();
        return;
    }

    list.replaceChildren(...plugins.map(plugin => {
        const item = document.createElement("li");
        const title = document.createElement("h2");
        title.textContent = plugin.name;
        const details = document.createElement("dl");
        for (const [label, value] of [
            ["ID", plugin.id], ["Version", plugin.version],
            ["Description", plugin.description], ["Author", plugin.author]
        ]) {
            const term = document.createElement("dt");
            term.textContent = label;
            const detail = document.createElement("dd");
            detail.textContent = value;
            details.append(term, detail);
        }
        item.append(title, details);
        return item;
    }));
}

async function refreshPlugins() {
    try {
        const response = await fetch("/api/plugins", { cache: "no-store" });
        if (!response.ok) {
            throw new Error("Plugin list request failed");
        }
        const plugins = await response.json();
        const snapshot = JSON.stringify(plugins);
        if (snapshot !== previousPlugins) {
            renderPlugins(plugins);
            previousPlugins = snapshot;
        }
        const message = plugins.length ? "" : "No plugins installed.";
        if (status.textContent !== message) {
            status.textContent = message;
        }
    } catch {
        status.textContent = "Unable to load plugins. Retrying shortly.";
    } finally {
        setTimeout(refreshPlugins, 3000);
    }
}

if (form) {
    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (!select.value || executing) {
            return;
        }
        const result = document.querySelector("#result");
        const error = document.querySelector("#execution-error");
        executing = true;
        updateControls();
        result.textContent = "";
        error.textContent = "";
        try {
            const response = await fetch(`/api/plugins/${encodeURIComponent(select.value)}/execute`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ text: document.querySelector("#text").value })
            });
            const body = await response.json();
            if (!response.ok) {
                error.textContent = body.error || "Unable to execute the plugin.";
            } else {
                result.textContent = body.result;
            }
        } catch {
            error.textContent = "Unable to execute the plugin.";
        } finally {
            executing = false;
            updateControls();
        }
    });
}

refreshPlugins();
