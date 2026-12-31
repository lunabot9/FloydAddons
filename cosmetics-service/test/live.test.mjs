import { it, expect } from "vitest";
import { Miniflare } from "miniflare";
import { build } from "esbuild";
import { createHash, randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";

it("notifies subscribers and serves only the current cape separately from the directory", async () => {
  const bundle = await build({ entryPoints: ["src/index.ts"], bundle: true, write: false, format: "esm" });
  const mf = new Miniflare({
    modules: true, script: bundle.outputFiles[0].text, compatibilityDate: "2026-07-16",
    d1Databases: ["DB"], durableObjects: { LIVE: { className: "AppearanceUpdates", useSQLite: true } }
  });
  const uuid = randomUUID(), id = uuid.replaceAll("-", ""), token = randomUUID();
  const hash = data => createHash("sha256").update(data).digest("hex");
  const fetch = (path, init) => mf.dispatchFetch("https://example.test/v1/" + path, init);
  const put = body => fetch("appearances/me", {
    method: "PUT", headers: { Authorization: "Bearer " + token }, body: JSON.stringify(body)
  });
  try {
    const db = await mf.getD1Database("DB");
    await db.exec(readFileSync("migrations/0001_initial.sql", "utf8").replace(/\s+/g, " "));
    await db.prepare("INSERT INTO sessions VALUES (?, ?, ?, ?)").bind(hash(token), id, Date.now()+60000, Date.now()).run();
    const ws = (await fetch("live", { headers: { Upgrade: "websocket" } })).webSocket;
    ws.accept();
    const next = () => new Promise(resolve => ws.addEventListener("message", e => resolve(e.data), { once: true }));
    const ready = next();
    ws.send(id);
    expect(await ready).toBe("ready");
    const changed = next();
    const bytes = Buffer.from([0,1,0,1,0,1,0,100,255,1,2,3]);
    const capePixels = bytes.toString("base64");
    expect((await put({ model:{ enabled:true, id:"Low Poly Tung" }, chinaHat:{ enabled:true, angles:27 },
      cape:{ enabled:true }, capePixels })).status).toBe(200);
    expect(await changed).toBe("changed");
    const directory = await (await fetch("appearances?uuids="+uuid)).json();
    const row = directory.appearances[uuid];
    expect(row.model.id).toBe("Low Poly Tung");
    expect(row.chinaHat.angles).toBe(27);
    expect(row.cape.id).toBe(hash(capePixels));
    expect(row.capePixels).toBeUndefined();
    const path = "capes/"+uuid+"/"+row.cape.id;
    expect(Buffer.from(await (await fetch(path)).arrayBuffer())).toEqual(bytes);
    expect((await put({})).status).toBe(200);
    expect((await fetch(path)).status).toBe(404);
    ws.close();
  } finally { await mf.dispose(); }
}, 15000);
