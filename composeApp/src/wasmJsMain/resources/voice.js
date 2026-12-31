// A session owns the microphone and worker. No audio is persisted or sent over the network.
globalThis.apagarVoice = function (command, language, base, hashes, reply) {
    const cacheName = "apagar-voice-v1";
    // Keep the original Cache Storage key for offline installs. Never fetch it from GitHub.
    const runtime = "https://raw.githubusercontent.com/defconradio/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/web/tinyasr.wasm";
    const runtimeSource = new URL("tinyasr.wasm", document.baseURI).href;
    const files = Object.entries(hashes).map(([name, hash]) => [base + name + ".gz", hash]);
    files.push([runtime, "feaf674f85b66ff80243397f3c10f103d5eef92ffae277490601ea45af2eb0e7"]);
    const controller = new AbortController();
    let context, stream, node, worker, stopped = false, closed = false;
    const send = data => { if (!closed) reply({ done: false, failed: false, ready: false, ...data }); };
    const fail = () => send({ done: true, failed: true });
    const release = () => {
        stream?.getTracks().forEach(track => track.stop());
        node?.disconnect();
        context?.close().catch(() => {});
        stream = node = context = null;
    };
    const stop = () => {
        if (stopped || closed) return;
        stopped = true;
        // Flush the last, possibly short block before finishing the recognition session.
        node.port.postMessage("finish");
    };
    const close = () => {
        closed = true;
        controller.abort();
        release();
        worker?.terminate();
        document.removeEventListener("visibilitychange", visibility);
    };
    const visibility = () => { if (document.hidden) fail(); };

    async function download(url) {
        const signal = controller.signal;
        for (let attempt = 0; ; attempt++) {
            signal.throwIfAborted();
            try {
                const response = await fetch(url, { signal, credentials: "omit", cache: "no-store" });
                if (response.ok) return await response.arrayBuffer();
                if (response.status !== 408 && response.status !== 429 && response.status < 500) {
                    throw new Error(`HTTP ${response.status}`);
                }
            } catch (error) {
                // A connection can drop while receiving the body, not just before the headers.
                if (signal.aborted || error.name !== "TypeError") throw error;
            }
            if (attempt === 2) throw new Error("TinyASR download interrupted");
            await new Promise(resolve => setTimeout(resolve, 500 * 2 ** attempt));
        }
    }

    async function manage() {
        if (command === "delete") {
            await caches.delete(cacheName);
            return send({ done: true });
        }
        const cache = await caches.open(cacheName);
        for (const [i, [url, hash]] of files.entries()) {
            if (closed) return;
            if (!await cache.match(url)) {
                if (command === "check") return send({ done: true });
                const bytes = await download(url === runtime ? runtimeSource : url);
                const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
                if (Array.from(digest, b => b.toString(16).padStart(2, "0")).join("") !== hash) return fail();
                if (closed) return;
                await cache.put(url, new Response(bytes));
            }
            if (command === "download") send({ progress: Math.round(100 * (i + 1) / files.length) });
        }
        send({ done: true, ready: true });
    }

    async function record() {
        document.addEventListener("visibilitychange", visibility);
        context = new AudioContext();
        await context.resume();
        if (closed) return;
        const mic = await navigator.mediaDevices.getUserMedia({
            audio: { channelCount: 1, echoCancellation: false, noiseSuppression: false, autoGainControl: false }
        });
        if (closed) return mic.getTracks().forEach(track => track.stop());
        stream = mic;
        mic.getAudioTracks()[0].onended = fail;
        const source = context.createMediaStreamSource(mic);
        const url = URL.createObjectURL(new Blob([`(${voiceProcessor})()`], { type: "text/javascript" }));
        try { await context.audioWorklet.addModule(url); } finally { URL.revokeObjectURL(url); }
        if (closed) return;
        const workerUrl = URL.createObjectURL(new Blob([`(${voiceWorker})()`], { type: "text/javascript" }));
        try { worker = new Worker(workerUrl); } finally { URL.revokeObjectURL(workerUrl); }
        worker.onerror = worker.onmessageerror = fail;
        worker.onmessage = ({ data }) => send(data);
        worker.postMessage({ cacheName, base, runtime, language });
        node = new AudioWorkletNode(context, "voice-input");
        node.onprocessorerror = fail;
        node.port.onmessage = ({ data }) => {
            if (closed) return;
            if (data === "finish") {
                release();
                worker.postMessage("finish");
            } else worker.postMessage(data, [data.buffer]);
        };
        source.connect(node).connect(context.destination);
        send({ seconds: 0 });
    }
    (command === "record" ? record() : manage()).catch(fail);
    return { stop, close };
};

// AudioWorklet runs at the input device's rate. Average input samples into 16 kHz mono blocks.
function voiceProcessor() {
    class Input extends AudioWorkletProcessor {
        constructor() {
            super();
            this.block = new Float32Array(1600);
            this.index = this.phase = this.sum = this.count = 0;
            this.port.onmessage = () => {
                this.finished = true;
                if (this.index) this.port.postMessage(this.block.slice(0, this.index));
                this.port.postMessage("finish");
            };
        }
        process(inputs) {
            if (this.finished) return false;
            const channel = inputs[0][0];
            if (!channel) return true;
            for (const sample of channel) {
                this.sum += sample;
                this.count++;
                this.phase += 16000;
                if (this.phase >= sampleRate) {
                    this.phase -= sampleRate;
                    this.block[this.index++] = this.sum / this.count;
                    this.sum = this.count = 0;
                    if (this.index === this.block.length) {
                        this.port.postMessage(this.block);
                        this.index = 0;
                    }
                }
            }
            return true;
        }
    }
    registerProcessor("voice-input", Input);
}

// One worker per recording: terminating it releases Wasm linear memory, including the model.
function voiceWorker() {
    const sampleRate = 16000, detectionStep = sampleRate / 2;
    let cache, base, x, vad, lid, lang, session, samples = 0, pending = [];
    let candidate = "", nextCheck = sampleRate + detectionStep;
    let tentative = false, recognizer;
    const decoder = new TextDecoder();
    function str(ptr) {
        const bytes = new Uint8Array(x.memory.buffer);
        return decoder.decode(bytes.subarray(ptr, bytes.indexOf(0, ptr)));
    }
    function load(bytes) {
        const ptr = x.tinyasr_alloc(bytes.byteLength);
        new Uint8Array(x.memory.buffer, ptr, bytes.byteLength).set(bytes);
        return [ptr, bytes.byteLength];
    }
    const string = text => load(new TextEncoder().encode(text + "\0"))[0];
    async function model(name) {
        const data = await cache.match(base + name + ".gz");
        const stream = data.body.pipeThrough(new DecompressionStream("gzip"));
        return load(new Uint8Array(await new Response(stream).arrayBuffer()));
    }
    async function init(config) {
        base = config.base;
        lang = config.language === "auto" ? "" : config.language;
        cache = await caches.open(config.cacheName);
        const module = await (await cache.match(config.runtime)).arrayBuffer();
        x = (await WebAssembly.instantiate(module, { env: { now: () => performance.now() / 1000 } })).instance.exports;
        vad = await model("silero_vad.onnx");
        if (!lang) {
            const bytes = await model("tinylid.bin");
            lid = x.tinylid_load(...bytes);
            x.tinyasr_dealloc(...bytes);
            if (!lid || x.tinylid_set_vad(lid, ...vad) !== 0) throw Error("TinyLID");
        }
    }
    function detect(final) {
        const pcm = x.tinyasr_alloc(samples * 4);
        const buffer = new Float32Array(x.memory.buffer, pcm, samples);
        let offset = 0;
        for (const chunk of pending) {
            buffer.set(chunk, offset);
            offset += chunk.length;
        }
        const out = x.tinyasr_alloc(32), probability = x.tinyasr_alloc(4);
        const candidates = string("es,en");
        const status = x.tinylid_detect(lid, pcm, samples, candidates, out, 32, probability);
        const guess = status === 1 ? str(out) : "";
        const confidence = new Float32Array(x.memory.buffer, probability, 1)[0];
        x.tinyasr_dealloc(pcm, samples * 4);
        x.tinyasr_dealloc(out, 32);
        x.tinyasr_dealloc(probability, 4);
        x.tinyasr_dealloc(candidates, 6);
        if (status < 0) throw Error("Language detection");
        // A winner among ES/EN can still carry almost no probability across TinyLID's languages.
        const stable = confidence >= 0.7 || (guess === candidate && confidence >= 0.05);
        if (!guess && !final) {
            pending = pending.slice(-10);
            samples = pending.reduce((n, chunk) => n + chunk.length, 0);
        } else if (final || stable || samples >= 3 * sampleRate) {
            lang = guess;
            tentative = !stable;
        }
        candidate = guess;
        nextCheck = Math.min(samples + detectionStep, 3 * sampleRate);
    }
    async function open() {
        if (lid) x.tinylid_free(lid);
        // The Spanish pack supports both languages, so a short retry needs no second model.
        const weights = await model(lang === "en" && !tentative ? "en-ru-uk.tzf" : "en-es-it-pt.tzf");
        const err = x.tinyasr_alloc(256);
        recognizer = x.tinyasr_load(...weights, ...vad, err, 256);
        x.tinyasr_dealloc(...weights);
        if (!recognizer) throw Error(str(err));
        startSession(err);
    }
    function startSession(err) {
        session = x.tinyasr_session_new(recognizer, string(lang), x.tinyasr_clock(), 4, 0, err, 256);
        if (!session) throw Error(str(err));
        x.tinyasr_dealloc(err, 256);
    }
    function push(chunk) {
        const bytes = load(new Uint8Array(chunk.buffer, chunk.byteOffset, chunk.byteLength));
        const events = str(x.tinyasr_session_push(session, bytes[0], chunk.length));
        x.tinyasr_dealloc(...bytes);
        return events;
    }
    function decodeShortClip() {
        const events = pending.flatMap(chunk => JSON.parse(push(chunk)));
        events.push(...JSON.parse(str(x.tinyasr_session_finish(session))));
        return events;
    }
    let elapsed = 0;
    async function handle(data) {
        if (data.cacheName) return init(data);
        const final = data === "finish";
        if (!final) {
            pending.push(data);
            samples += data.length;
            elapsed += data.length;
        }
        const seconds = Math.floor(elapsed / sampleRate);
        if (!lang && samples && (final || samples >= nextCheck)) detect(final);
        if (lang && !session) await open();
        // Only replay an undecided short clip, never previously streamed or manually selected speech.
        if (final && tentative && session && pending.length) {
            let events = decodeShortClip();
            if (!events.some(e => e.type === "commit" && e.words.length)) {
                x.tinyasr_session_free(session);
                lang = lang === "en" ? "es" : "en";
                startSession(x.tinyasr_alloc(256));
                events = decodeShortClip();
            }
            postMessage({ done: true, events: JSON.stringify(events), lang: "", seconds });
            return;
        }
        if (session) {
            for (const chunk of pending) {
                const events = push(chunk);
                if (events !== "[]") postMessage({ events, lang, seconds });
            }
            pending = [];
        }
        if (final) {
            const events = session ? str(x.tinyasr_session_finish(session)) : "[]";
            // An empty final language keeps "Detect and remember" armed for the next recording.
            postMessage({ done: true, events, lang: tentative ? "" : lang, seconds });
        } else if (elapsed % 16000 === 0) postMessage({ seconds, lang });
    }
    // Serialise chunks even while the first detection is loading the chosen model.
    let queue = Promise.resolve();
    self.onmessage = ({ data }) => {
        queue = queue.then(() => handle(data)).catch(() => postMessage({ done: true, failed: true }));
    };
}
