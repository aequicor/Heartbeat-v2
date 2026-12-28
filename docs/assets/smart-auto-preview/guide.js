// Only copy the Markdown in the example, including any inner code fences.
document.querySelectorAll(".preview-guide pre > code.language-markdown").forEach((code) => {
    const actions = document.createElement("div");
    actions.className = "example-actions";
    actions.textContent = "Markdown";

    const button = document.createElement("button");
    button.type = "button";
    button.className = "btn btn-sm btn-outline-secondary";
    button.textContent = "Скопировать";
    button.setAttribute("aria-live", "polite");
    actions.append(button);
    code.parentElement.before(actions);

    let reset;
    button.addEventListener("click", async () => {
        clearTimeout(reset);
        try {
            await navigator.clipboard.writeText(code.textContent.replace(/\n$/, ""));
            button.textContent = "Скопировано";
        } catch {
            const range = document.createRange();
            range.selectNodeContents(code);
            const selection = window.getSelection();
            selection.removeAllRanges();
            selection.addRange(range);
            button.textContent = "Скопируйте вручную";
        }
        reset = setTimeout(() => { button.textContent = "Скопировать"; }, 3000);
    });
});

// Markdown tables stay usable without JavaScript. Filter the same rows that readers and search see.
const previewCatalog = document.getElementById("preview-catalog");
if (previewCatalog) setupPreviewCatalog(previewCatalog);

function setupPreviewCatalog(catalog) {
    const groups = Array.from(catalog.querySelectorAll(".case-set"));
    const rows = groups.flatMap(group => Array.from(group.querySelectorAll("tbody tr"), row => {
        const [source, before, action, result] = row.cells;
        const category = source.querySelector("span").textContent;
        const section = group.querySelector("h2").textContent;
        const id = source.querySelector("a").id;
        const refs = source.querySelector("small").textContent.split(" ");
        const details = {
            id, section, category, refs,
            before: before.textContent,
            action: action.textContent,
            expectedOrObserved: Array.from(result.childNodes, node =>
                node.nodeName === "BR" ? "\n" : node.textContent
            ).join(""),
        };
        const text = Object.values(details).join(" ").toLowerCase();
        return { row, details, text };
    }));

    const tools = document.createElement("div");
    tools.className = "case-tools";
    tools.innerHTML = `
        <input type="search" class="form-control" placeholder="Действие, ID, Q7 или C27" aria-label="Поиск сценариев">
        <select class="form-select" aria-label="Тип сценария"><option value="">Все типы</option></select>
        <button type="button" class="btn btn-outline-secondary">Сбросить</button>
        <button type="button" class="btn btn-outline-primary">Скачать JSON</button>
        <output aria-live="polite"></output>`;
    const input = tools.querySelector("input");
    const type = tools.querySelector("select");
    const [reset, download] = tools.querySelectorAll("button");
    const output = tools.querySelector("output");
    for (const label of new Set(rows.map(item => item.details.category))) {
        type.add(new Option(label, label));
    }
    catalog.prepend(tools);

    function update() {
        const words = input.value.trim().toLowerCase().split(/\s+/);
        let count = 0;
        for (const { row, text, details } of rows) {
            const matches = words.every(word => {
                if (/^[cq]\d+$/.test(word)) return details.refs.includes(word.toUpperCase());
                if (/^(cm\d+|[a-z]+-\d+)$/.test(word)) return details.id === word.toUpperCase();
                return text.includes(word);
            });
            row.hidden = !matches || (type.value !== "" && details.category !== type.value);
            if (!row.hidden) count++;
        }
        for (const group of groups) group.hidden = !group.querySelector("tbody tr:not([hidden])");
        output.textContent = count ? `Показано ${count} из ${rows.length}` : "Совпадений нет. Попробуйте другое слово или сбросьте фильтры.";
        download.disabled = count === 0;
    }

    function clearFilters() {
        type.value = "";
        input.value = "";
        update();
    }

    input.addEventListener("input", update);
    type.addEventListener("change", update);
    reset.addEventListener("click", () => {
        clearFilters();
        input.focus();
    });
    download.addEventListener("click", () => {
        const data = rows.filter(item => !item.row.hidden).map(item => item.details);
        const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
        const link = document.createElement("a");
        link.href = URL.createObjectURL(blob);
        link.download = "smart-auto-preview-cases.json";
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 1000);
    });
    function revealTarget() {
        const target = document.getElementById(location.hash.slice(1));
        if (target && catalog.contains(target)) {
            if (target.closest("[hidden]")) clearFilters();
            target.scrollIntoView({ block: "start", behavior: "instant" });
        }
    }
    window.addEventListener("hashchange", revealTarget);
    update();
    if (location.hash) window.addEventListener("load", revealTarget, { once: true });
}
