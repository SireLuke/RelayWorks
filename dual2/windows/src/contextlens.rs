use serde::{de::DeserializeOwned, Deserialize, Serialize};
use serde_json::{json, Value};
use std::{
    fs::File,
    io::Read,
    path::Path,
    sync::{
        atomic::{AtomicU64, Ordering},
        mpsc, Arc, Mutex,
    },
    time::Duration,
};
use tauri::{AppHandle, Manager, Webview};
use url::Url;

use crate::Deck;

pub type Documents = Arc<[AtomicU64; 4]>;

pub struct Pilot {
    pub port: u16,
    pub documents: Documents,
    pub test: bool,
    generation: u64,
    open: Option<Ticket>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
struct Ticket {
    blade: usize,
    generation: u64,
    document: u64,
    url: Url,
}

impl Pilot {
    pub fn new(port: u16, documents: Documents, test: bool) -> Self {
        Self {
            port,
            documents,
            test,
            generation: 0,
            open: None,
        }
    }

    pub fn invalidate(&mut self) {
        self.generation = self.generation.wrapping_add(1);
        self.open = None;
    }

    pub fn is_open(&self, blade: usize) -> bool {
        self.open
            .as_ref()
            .is_some_and(|ticket| self.current(ticket, blade))
    }

    pub fn expire(&mut self, blade: usize) -> bool {
        if self.open.is_none() || self.is_open(blade) {
            return false;
        }
        self.invalidate();
        true
    }

    fn ticket(&self, blade: usize, url: Url) -> Result<Ticket, &'static str> {
        let expected = format!("http://127.0.0.1:{}/blade/{}", self.port, blade + 1);
        if url.as_str() != expected {
            return Err("Explain selection is limited to the owned test page for this blade.");
        }
        // Odd epochs are in-flight navigations. A loaded document has a nonzero even epoch.
        let document = self.documents[blade].load(Ordering::SeqCst);
        if document == 0 || document % 2 != 0 {
            return Err("Wait for the owned test page to finish loading.");
        }
        Ok(Ticket {
            blade,
            generation: self.generation,
            document,
            url,
        })
    }

    fn current(&self, ticket: &Ticket, blade: usize) -> bool {
        ticket.blade == blade
            && ticket.generation == self.generation
            && ticket.document == self.documents[blade].load(Ordering::SeqCst)
    }
}

fn trusted_shell(view: &Webview) -> bool {
    view.label() == "shell"
        && view.url().ok().is_some_and(|url| {
            url.scheme() == "http"
                && url.host_str() == Some("tauri.localhost")
                && matches!(url.path(), "/" | "/index.html")
        })
}

#[derive(Deserialize)]
struct Selection {
    text: String,
    context: String,
    url: Url,
}

#[tauri::command]
pub async fn explain_selection(app: AppHandle, webview: Webview) -> Result<Value, String> {
    let shell = webview.clone();
    let (ticket, view, root) = on_ui(&app, move |app| {
        if !trusted_shell(&shell) {
            return Err("Local shell only.".into());
        }
        let state = app.state::<Mutex<Deck>>();
        let mut deck = state.lock().map_err(|_| "Deck unavailable.")?;
        let blade = deck.active;
        let view = app
            .get_webview(&format!("blade{}", blade + 1))
            .ok_or("Missing active blade.")?;
        let pilot = deck
            .pilot
            .as_mut()
            .ok_or("ContextLens pilot is disabled.")?;
        pilot.invalidate();
        let ticket = pilot.ticket(blade, view.url().map_err(|_| "Page unavailable.")?)?;
        Ok((ticket, view, deck.root.clone()))
    })
    .await?;
    let script = include_str!("read-selection.js").replace(
        "__EXPECTED_URL__",
        &serde_json::to_string(ticket.url.as_str()).expect("URL is serializable"),
    );
    let (send, receive) = mpsc::channel();
    view.eval_with_callback(script, move |result| {
        let _ = send.send(result);
    })
    .map_err(|_| "Could not read the active blade.")?;
    let (selection, evidence) = tauri::async_runtime::spawn_blocking(move || {
        let raw = receive
            .recv_timeout(Duration::from_secs(2))
            .map_err(|_| "Selection read timed out.")?;
        let selection: Selection = serde_json::from_str(&raw)
            .map_err(|_| "Select ordinary page text on the active test blade.")?;
        if selection.text.trim().is_empty()
            || selection.text.len() > 2000
            || selection.context.len() > 4800
        {
            return Err("Selection is empty or exceeds the pilot limit.");
        }
        let evidence = providers(&root, selection.text.trim());
        Ok((selection, evidence))
    })
    .await
    .map_err(|_| "Selection worker stopped.")??;
    on_ui(&app, move |app| {
        let state = app.state::<Mutex<Deck>>();
        let mut deck = state.lock().map_err(|_| "Deck unavailable.")?;
        let blade = deck.active;
        let pilot = deck.pilot.as_mut().ok_or("ContextLens pilot is disabled.")?;
        if !trusted_shell(&webview) || !pilot.current(&ticket, blade) || selection.url != ticket.url
            || view.url().ok().as_ref() != Some(&ticket.url) {
            return Err("The active blade or document changed. Select text again.".into());
        }
        pilot.open = Some(ticket);
        if deck.arrange(&app).is_err() {
            if let Some(pilot) = deck.pilot.as_mut() { pilot.invalidate(); }
            let _ = deck.arrange(&app);
            return Err("Could not open the ContextLens panel.".into());
        }
        Ok(json!({"blade": blade, "selection": selection.text, "context": selection.context, "evidence": evidence}))
    }).await
}

async fn on_ui<T: Send + 'static>(
    app: &AppHandle,
    action: impl FnOnce(AppHandle) -> Result<T, String> + Send + 'static,
) -> Result<T, String> {
    let (send, mut receive) = tauri::async_runtime::channel(1);
    let handle = app.clone();
    app.run_on_main_thread(move || {
        let _ = send.try_send(action(handle));
    })
    .map_err(|_| "Deck closed.")?;
    receive
        .recv()
        .await
        .ok_or_else(|| "Deck closed.".to_string())?
}

fn read_index<T: DeserializeOwned>(root: &Path, filename: &str) -> Option<T> {
    let mut bytes = Vec::new();
    File::open(root.join(filename))
        .ok()?
        .take(32769)
        .read_to_end(&mut bytes)
        .ok()?;
    if bytes.len() > 32768 {
        return None;
    }
    serde_json::from_slice(bytes.strip_prefix(&[0xef, 0xbb, 0xbf]).unwrap_or(&bytes)).ok()
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ArchiveIndex {
    schema: String,
    archive_version: String,
    queries: Vec<ArchiveQuery>,
    articles: Vec<Article>,
}

#[derive(Deserialize)]
struct ArchiveQuery {
    query: String,
    ids: Vec<String>,
}

#[derive(Deserialize, Serialize)]
struct Article {
    id: String,
    title: String,
    text: String,
    truncated: bool,
}

impl ArchiveIndex {
    fn find<'a>(&'a self, query: &'a str) -> impl Iterator<Item = &'a str> {
        self.queries
            .iter()
            .filter(move |entry| entry.query.eq_ignore_ascii_case(query))
            .flat_map(|entry| entry.ids.iter().map(String::as_str))
            .take(5)
    }

    fn read(&self, id: &str) -> Option<&Article> {
        self.articles
            .iter()
            .find(|article| id.starts_with("kiwix:") && article.id == id)
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct LeanIndex {
    schema: String,
    lean_version: String,
    mathlib_commit: String,
    declarations: Vec<Declaration>,
}

#[derive(Deserialize, Serialize)]
struct Declaration {
    name: String,
    module: String,
    statement: String,
    axioms: Vec<String>,
}

fn providers(root: &Path, query: &str) -> Value {
    let archive = read_index::<ArchiveIndex>(root, "contextlens-kiwix.json")
        .filter(|index| index.schema == "contextlens.kiwix/v1");
    let lean = read_index::<LeanIndex>(root, "contextlens-lean.json")
        .filter(|index| index.schema == "contextlens.lean/v1");
    let kiwix = match archive {
        None => json!({"status":"unavailable"}),
        Some(index) => {
            let ids: Vec<_> = index.find(query).collect();
            let article = ids.iter().find_map(|id| index.read(id));
            json!({"status": if article.is_some() {"found"} else {"missing"},
                "classification":"archive_reference","archiveVersion":index.archive_version,
                "ids":ids,"article":article})
        }
    };
    let lean = match lean {
        None => json!({"status":"unavailable"}),
        Some(index) => {
            let declaration = index.declarations.iter().find(|item| item.name == query);
            match declaration {
                None => json!({"status":"missing"}),
                Some(item) => {
                    json!({"status":"found","classification":"checked_declaration_receipt",
                    "id":format!("lean:{}:{}", index.mathlib_commit, item.name),
                    "leanVersion":index.lean_version,"mathlibCommit":index.mathlib_commit,"declaration":item})
                }
            }
        }
    };
    json!({"kiwix":kiwix,"lean":lean})
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tickets_are_scoped_to_blade_document_and_request() {
        let documents = Arc::new(std::array::from_fn(|_| AtomicU64::new(2)));
        let mut pilot = Pilot::new(8080, documents.clone(), false);
        let url = Url::parse("http://127.0.0.1:8080/blade/1").unwrap();
        let ticket = pilot.ticket(0, url.clone()).unwrap();
        assert!(pilot.current(&ticket, 0));
        assert!(!pilot.current(&ticket, 1));
        assert!(pilot.ticket(1, url.clone()).is_err());
        pilot.invalidate();
        assert!(!pilot.current(&ticket, 0));
        let ticket = pilot.ticket(0, url.clone()).unwrap();
        documents[0].store(3, Ordering::SeqCst);
        assert!(!pilot.current(&ticket, 0));
        assert!(pilot.ticket(0, url.clone()).is_err());
        documents[0].store(4, Ordering::SeqCst);
        assert!(!pilot.current(&ticket, 0));
        assert!(pilot.ticket(0, url).is_ok());
    }
}
