// A session owns the microphone and worker. No audio is persisted or sent over the network.
globalThis.apagarVoice = function (command, language, base, hashes, reply) {
    const cacheName = "apagar-voice-v1";
    const runtime = "https://raw.githubusercontent.com/defconradio/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/web/tinyasr.wasm";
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
                const response = await fetch(url, { signal: controller.signal, credentials: "omit" });
                if (!response.ok) return fail();
                const bytes = await response.arrayBuffer();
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
        // Match Android: keep one second of pre-roll, then require a strong or repeated guess.
        if (!guess && !final) {
            pending = pending.slice(-10);
            samples = pending.reduce((n, chunk) => n + chunk.length, 0);
        } else if (final || confidence >= 0.7 || guess === candidate || samples >= 3 * sampleRate) {
            lang = guess;
        }
        candidate = guess;
        nextCheck = Math.min(samples + detectionStep, 3 * sampleRate);
    }
    async function open() {
        if (lid) x.tinylid_free(lid);
        const weights = await model(lang === "en" ? "en-ru-uk.tzf" : "en-es-it-pt.tzf");
        const err = x.tinyasr_alloc(256);
        const m = x.tinyasr_load(...weights, ...vad, err, 256);
        x.tinyasr_dealloc(...weights);
        if (!m) throw Error(str(err));
        session = x.tinyasr_session_new(m, string(lang), x.tinyasr_clock(), 4, 0, err, 256);
        if (!session) throw Error(str(err));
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
        if (session) {
            for (const chunk of pending) {
                const bytes = load(new Uint8Array(chunk.buffer, chunk.byteOffset, chunk.byteLength));
                const events = str(x.tinyasr_session_push(session, bytes[0], chunk.length));
                x.tinyasr_dealloc(...bytes);
                if (events !== "[]") postMessage({ events, lang, seconds });
            }
            pending = [];
        }
        if (final) {
            const events = session ? str(x.tinyasr_session_finish(session)) : "[]";
            postMessage({ done: true, events, lang, seconds });
        } else if (elapsed % 16000 === 0) postMessage({ seconds, lang });
    }
    // Serialise chunks even while the first detection is loading the chosen model.
    let queue = Promise.resolve();
    self.onmessage = ({ data }) => {
        queue = queue.then(() => handle(data)).catch(() => postMessage({ done: true, failed: true }));
    };
}
