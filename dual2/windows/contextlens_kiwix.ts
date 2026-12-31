// Run explicitly with Deno against the existing PAN ArchiveSource and a local Kiwix server.
// Write stdout to contextlens-kiwix.json in the disposable pilot profile.
const [archiveModule, endpoint, book, revision, query] = Deno.args;
if (!archiveModule || !endpoint || !book || !revision || !query || query.length > 500) {
  throw new Error("Arguments: PAN archive index.ts file URL, loopback Kiwix URL, book, revision, query");
}
const moduleUrl = new URL(archiveModule);
const server = new URL(endpoint);
if (moduleUrl.protocol !== "file:" || server.protocol !== "http:" || server.hostname !== "127.0.0.1" ||
    !server.port || server.username || server.password || server.pathname !== "/" || server.search || server.hash) {
  throw new Error("Use a local PAN module and an explicit HTTP loopback Kiwix port");
}
const { KiwixServeSource, findInArchive } = await import(moduleUrl.href);
const source = new KiwixServeSource({ baseUrl: server.origin });
const hits = await findInArchive(source, book, query, 5);
const articles = [];
if (hits.length) {
  const article = await source.getArticle(hits[0].book, hits[0].path);
  const text = article.text.slice(0, 2500);
  articles.push({ id: article.id, title: article.title ?? hits[0].title, text,
    truncated: article.truncated || text.length < article.text.length });
}
console.log(JSON.stringify({ schema: "contextlens.kiwix/v1", archiveVersion: revision,
  queries: [{ query, ids: hits.map((hit: { id: string }) => hit.id) }], articles }, null, 2));
