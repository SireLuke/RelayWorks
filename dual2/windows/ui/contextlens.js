"use strict";

const explainButton = $("#explain-selection");
const contextDialog = $("#contextlens");
const contextResults = $("#contextlens-results");
const opacitySlider = $("#contextlens-alpha");

function applyContextOpacity(value) {
  const opacity = ContextLensCore.opacity(value);
  contextDialog.style.setProperty("--contextlens-alpha", String(opacity / 100));
  opacitySlider.value = opacity;
  $("#contextlens-percent").textContent = opacity + "%";
}

opacitySlider.addEventListener("input", () => applyContextOpacity(opacitySlider.value));

window.clearContextLens = () => {
  $("#contextlens-selection").textContent = "";
  contextResults.replaceChildren();
  if (contextDialog.open) contextDialog.close();
};

contextDialog.addEventListener("close", () => {
  window.clearContextLens();
  void action("contextlens-close");
});

function explanation(title, statement, provenance) {
  const article = document.createElement("article");
  const heading = document.createElement("h2");
  const detail = document.createElement("p");
  const source = document.createElement("p");
  heading.textContent = title;
  detail.textContent = statement;
  source.textContent = provenance;
  source.className = "provenance";
  article.append(heading, detail, source);
  contextResults.append(article);
}

function renderExplanation(result) {
  const core = ContextLensCore;
  const resolved = core.resolve(result.selection, result.context);
  const node = core.node(resolved.id, result.selection, result.context);
  $("#contextlens-selection").textContent = model.workspace.Blades[result.blade].Name + " · " + result.selection;
  contextResults.replaceChildren();
  explanation(node.id ? node.name : "Unresolved selection",
    node.id === "formula" ? node.p[2] : node.p[0],
    node.id ? node.status + " · contextlens:0.2.1:" + node.id : node.status);

  const { kiwix, lean } = result.evidence;
  if (kiwix.status === "found") {
    explanation(kiwix.article.title, kiwix.article.text,
      "Archive reference · " + kiwix.article.id + " · " + kiwix.archiveVersion + (kiwix.article.truncated ? " · excerpt" : ""));
  } else {
    explanation("Kiwix", kiwix.status === "missing" ? "No matching cached article." : "Offline archive index unavailable.", "Archive reference");
  }
  if (lean.status === "found") {
    const axioms = lean.declaration.axioms.length ? "Axioms: " + lean.declaration.axioms.join(", ") : "No reported axiom dependencies";
    explanation(lean.declaration.name, lean.declaration.statement,
      "Checked declaration receipt · " + lean.id + " · Lean " + lean.leanVersion + " · " + lean.declaration.module + " · " + axioms);
  } else {
    explanation("Lean / Mathlib", lean.status === "missing" ? "No exact declaration in the index." : "Declaration index unavailable.", "Exact lookup");
  }
}

explainButton.addEventListener("click", async () => {
  const request = ++revision;
  explainButton.disabled = true;
  try {
    const result = await window.__TAURI_INTERNALS__.invoke("explain_selection");
    if (revision !== request || model.workspace.Active !== result.blade) {
      await action("contextlens-close");
      return;
    }
    revision++;
    renderExplanation(result);
    applyContextOpacity(opacitySlider.value);
    contextDialog.showModal();
  } catch (error) {
    if (revision === request) status(String(error));
  } finally {
    explainButton.disabled = false;
  }
});
