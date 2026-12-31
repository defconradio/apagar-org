import { sha256 } from "@noble/hashes/sha2.js";
import { bytesToHex } from "@noble/hashes/utils.js";
import { modelUrl } from "./cpu-models.mjs";

// OPFS commits a writable file only on close. A failed or interrupted first write
// leaves at most a zero-length handle, which must never count as an installation.
const filename = model => `apagar-${model.sha256}.gguf`;

export async function installed(model) {
    const root = await navigator.storage.getDirectory();
    try {
        const handle = await root.getFileHandle(filename(model));
        const file = await handle.getFile();
        return file.size === model.bytes ? file : null;
    } catch (error) {
        if (error.name !== "NotFoundError") throw error;
        return null;
    }
}

export async function remove(model) {
    const root = await navigator.storage.getDirectory();
    try {
        await root.removeEntry(filename(model));
    } catch (error) {
        if (error.name !== "NotFoundError") throw error;
    }
}

export async function download(model, temporary = false) {
    // A private profile may have a smaller total quota than one GGUF, even on a large disk.
    if (!temporary && navigator.storage.estimate) {
        const estimate = await navigator.storage.estimate().catch(() => null);
        if (estimate?.quota < model.bytes) throw new DOMException("Model exceeds quota", "QuotaExceededError");
    }
    const response = await fetch(modelUrl(model), {
        cache: "no-store", credentials: "omit", referrerPolicy: "no-referrer",
    });
    if (!response.ok || !response.body) throw new Error("download");
    let bytes = 0, percent = 0;
    const hash = sha256.create();
    const verified = response.body.pipeThrough(new TransformStream({
        transform(chunk, controller) {
            bytes += chunk.byteLength;
            if (bytes > model.bytes) throw new Error("integrity");
            hash.update(chunk);
            controller.enqueue(chunk);
            const next = Math.min(99, Math.floor(100 * bytes / model.bytes));
            if (next > percent) {
                percent = next;
                self.postMessage({ progress: percent / 100 });
            }
        },
        flush() {
            if (bytes !== model.bytes || bytesToHex(hash.digest()) !== model.sha256) {
                throw new Error("integrity");
            }
        },
    }));
    // The optional benchmark export must not replace the user's installed model.
    if (temporary) return new Response(verified).blob();
    const root = await navigator.storage.getDirectory();
    const handle = await root.getFileHandle(filename(model), { create: true });
    await verified.pipeTo(await handle.createWritable());
    self.postMessage({ progress: 1 });
}
