const maxPixels = 4_000_000;
const maxAxis = 4096;
const pngPrefix = "data:image/png;base64,";
const loadScript = (file) => new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = file;
    script.onload = resolve;
    script.onerror = () => reject(new Error("Diagram engine is unavailable"));
    document.head.appendChild(script);
});

let mermaidEngine;
async function renderMermaid(source) {
    mermaidEngine ??= loadScript("mermaid.min.js").then(() => {
        window.mermaid.initialize({
            startOnLoad: false,
            securityLevel: "strict",
            htmlLabels: false,
            suppressErrorRendering: true,
            maxTextSize: 32_768,
            maxEdges: 1000,
            secure: [
                "secure", "securityLevel", "startOnLoad", "suppressErrorRendering",
                "htmlLabels", "maxTextSize", "maxEdges",
            ],
        });
        return window.mermaid;
    });
    const mermaid = await mermaidEngine;
    try {
        const { svg } = await mermaid.render("aurora-diagram", source);
        return svg;
    } catch (error) {
        const location = error?.hash?.loc?.first_line;
        const preprocessed = /^[ \t]*\r?\n/.test(source) || /^[ \t]*(?:%%|---)/m.test(source);
        throw new MermaidSyntaxError(Number.isSafeInteger(location) && !preprocessed ? location : 0);
    }
}

class MermaidSyntaxError extends Error {
    constructor(line) {
        super("Mermaid rejected the diagram");
        this.line = line;
    }
}

let plantumlEngine;
async function renderPlantUml(source) {
    const starts = source.match(/^\s*@start\w+\b/gim) ?? [];
    if (starts.length > 1) throw new Error("Expected one PlantUML diagram");
    const standalone = starts.length ? source : `@startuml\n${source}\n@enduml`;
    // Local and remote user-supplied files never enter the renderer. Bundled
    // standard-library lookups use the renderer's own origin.
    window.PLANTUML_STDLIB_BASE = new URL("./", location.href).href;
    plantumlEngine ??= loadScript("viz-global.js").then(() => import("./plantuml.js"));
    const { renderToString } = await plantumlEngine;
    return new Promise((resolve, reject) => {
        renderToString(standalone.split(/\r\n|\r|\n/), resolve, (error) => reject(new Error(String(error))));
    });
}

class PlantUmlSyntaxError extends Error {
    constructor(line) {
        super("PlantUML rejected the diagram");
        this.line = line;
    }
}

function encodeSvg(markup) {
    return new Promise((resolve) => {
        const reader = new FileReader();
        reader.onload = () => {
            const encoded = String(reader.result).split(",", 2)[1];
            resolve(encoded && encoded.length <= 2_000_000 ? encoded : null);
        };
        reader.onerror = () => resolve(null);
        reader.readAsDataURL(new Blob([markup], { type: "image/svg+xml" }));
    });
}

async function rasterize(markup, format, pixelScale, hasPlantUmlHeader, clearBackground) {
    const document = new DOMParser().parseFromString(markup, "image/svg+xml");
    const svg = document.documentElement;
    if (svg.localName !== "svg") throw new Error("Diagram is not an SVG image");
    // PlantUML's browser API can return an error as an SVG. Its first group in
    // that case starts with the engine's green diagnostic version banner.
    const firstLabel = svg.querySelector("svg > g > text:first-child");
    if (format === "plantuml" && firstLabel?.getAttribute("fill") === "#33FF02" &&
        firstLabel.textContent.startsWith("PlantUML version ")) {
        const labels = svg.querySelectorAll("svg > g > text");
        const diagnostic = Array.from(labels, (label) => label.textContent.match(/\bline\s+(\d+)\b/i)).find(Boolean);
        const line = diagnostic ? Number(diagnostic[1]) - (hasPlantUmlHeader ? 0 : 1) : 0;
        throw new PlantUmlSyntaxError(line);
    }
    if (format === "plantuml" && clearBackground) {
        svg.style.removeProperty("background");
        svg.style.removeProperty("background-color");
    }
    const viewBox = svg.viewBox.baseVal;
    const width = viewBox.width || svg.width.baseVal.value;
    const height = viewBox.height || svg.height.baseVal.value;
    if (!(width > 0 && height > 0 && Number.isFinite(width) && Number.isFinite(height))) {
        throw new Error("Diagram has invalid dimensions");
    }
    // Fractional scales are legal: the previewer asks for the exact device pixels it displays, so the
    // raster is sampled ~1:1 instead of being minified (which drops the 1px connectors).
    if (!Number.isFinite(pixelScale) || pixelScale < 1 || pixelScale > 8) throw new Error("Invalid pixel scale");
    const axisLimit = pixelScale > 2 ? maxAxis * 2 : maxAxis;
    const pixelLimit = pixelScale > 2 ? maxPixels * 4 : maxPixels;
    const scale = Math.min(pixelScale, axisLimit / width, axisLimit / height, Math.sqrt(pixelLimit / (width * height)));
    if (!svg.hasAttribute("viewBox")) svg.setAttribute("viewBox", "0 0 " + width + " " + height);
    const serializer = new XMLSerializer();
    const vector = clearBackground ? serializer.serializeToString(svg) : null;
    svg.setAttribute("width", Math.max(1, Math.floor(width * scale)));
    svg.setAttribute("height", Math.max(1, Math.floor(height * scale)));
    const url = URL.createObjectURL(new Blob([serializer.serializeToString(svg)], { type: "image/svg+xml" }));
    try {
        const image = new Image();
        await new Promise((resolve, reject) => {
            image.onload = resolve;
            image.onerror = () => reject(new Error("Diagram image could not be decoded"));
            image.src = url;
        });
        const canvas = window.document.createElement("canvas");
        canvas.width = image.naturalWidth;
        canvas.height = image.naturalHeight;
        canvas.getContext("2d").drawImage(image, 0, 0);
        const png = canvas.toDataURL("image/png");
        if (!png.startsWith(pngPrefix) || png.length > 3_000_000) throw new Error("Diagram image is too large");
        return { data: png.slice(pngPrefix.length), width, height, svg: vector == null ? null : await encodeSvg(vector) };
    } finally {
        URL.revokeObjectURL(url);
    }
}

let result;
window.takeAuroraDiagramChunk = (offset, length) => result?.substring(offset, offset + length) ?? null;
window.startAuroraDiagram = async (format, encodedSource, pixelScale = 2, clearBackground = false) => {
    result = null;
    try {
        const source = new TextDecoder().decode(Uint8Array.from(atob(encodedSource), (character) => character.charCodeAt(0)));
        const svg = await (format === "mermaid" ? renderMermaid(source) : renderPlantUml(source));
        const raster = await rasterize(svg, format, pixelScale, /^\s*@start\w+\b/im.test(source), clearBackground);
        result = "ok:" + raster.width + ":" + raster.height + ":" + raster.data;
        if (raster.svg != null) result += ":" + raster.svg;
    } catch (error) {
        if (error instanceof PlantUmlSyntaxError) result = "syntax:" + error.line;
        else if (error instanceof MermaidSyntaxError) result = "mermaid-syntax:" + error.line;
        else result = "error";
    }
    window.auroraDiagramResult?.({ request: result });
};
