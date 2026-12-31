const qwenThinking = { temperature: 0.6, top_p: 0.95, top_k: 20, min_p: 0 };

// Only the explicit download command may fetch these immutable, text-only weights.
export const models = new Map([
    ["gemma-4-e2b", {
        repo: "gemma-4-E2B-it",
        reasoningBudget: 64,
        revision: "0314792d7f1f7e229411f620751375812bb9faf2",
        bytes: 3106738272,
        sha256: "740185b21d22ceb83a11c3aa62ad5842ef32c70f6096d756bbee85a1e4ec34b8",
    }],
    ["gemma-3-270m", {
        repo: "gemma-3-270m-it",
        revision: "c90975dbd40c0c7b275fefaae758c3415c906238",
        bytes: 253115424,
        sha256: "b1baabd6b729e4041822220d3e648e00d99cac5df86b10dffb77bcccf0688e39",
        legacy: "apagar-gemma3-270m-q4-v1",
    }],
    ["gemma-3-1b", {
        repo: "gemma-3-1b-it",
        revision: "f0b45be0aac41bd6a100a4b5734cad5f67255bfb",
        bytes: 806058272,
        sha256: "8270790f3ab69fdfe860b7b64008d9a19986d8df7e407bb018184caa08798ebd",
        legacy: "apagar-gemma3-1b-q4-v1",
    }],
    ["qwen3-1.7b", {
        repo: "Qwen3-1.7B",
        revision: "d7f544eead698dbd1f15126ef60b45a1e1933222",
        bytes: 1107409472,
        sha256: "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
        reasoningBudget: 256,
        thinkingSampling: qwenThinking,
        sampling: { temperature: 0.7, top_p: 0.8, top_k: 20, min_p: 0 },
    }],
    ["qwen3-0.6b", {
        repo: "Qwen3-0.6B",
        reasoningBudget: 256,
        thinkingSampling: qwenThinking,
        revision: "50968a4468ef4233ed78cd7c3de230dd1d61a56b",
        bytes: 396705472,
        sha256: "ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a",
        legacy: "apagar-qwen3-int8-v1",
    }],
    ["gemma-3-270m-abliterated-cpu", {
        repo: "mradermacher/Huihui-gemma-3-270m-it-abliterated-GGUF",
        file: "Huihui-gemma-3-270m-it-abliterated.Q4_K_M.gguf",
        revision: "83c473f7d9e75a6707ad00630b4e8c8e1f5897ed",
        bytes: 253115520,
        sha256: "266ae00044b9310413149fd5bd1feee59c883db2f9f96cc659067fb01e9fbfb4",
    }],
    ["gemma-4-e2b-abliterated-cpu", {
        repo: "mradermacher/Huihui-gemma-4-E2B-it-abliterated-GGUF",
        file: "Huihui-gemma-4-E2B-it-abliterated.Q4_K_M.gguf",
        revision: "0538cae708ae060ba4fff720297b79c672c339ff",
        bytes: 3427874272,
        sha256: "55044454df35c2e3b9f4ca7a52b27cc7b057b3b3547cd114183196c31f5062a8",
        reasoningBudget: 64,
    }],
    ["qwen3-0.6b-abliterated-cpu", {
        repo: "bartowski/mlabonne_Qwen3-0.6B-abliterated-GGUF",
        file: "mlabonne_Qwen3-0.6B-abliterated-Q4_K_M.gguf",
        revision: "685569d296a76f8189c3e88151ff36af1b65145e",
        bytes: 396704704,
        sha256: "cacbf2f07c675bee319a210a22244ad4a8ba86f79daf67b7ede1da14ce8e6b99",
        reasoningBudget: 256,
        thinkingSampling: qwenThinking,
    }],
    ["qwen3-1.7b-abliterated-cpu", {
        repo: "bartowski/mlabonne_Qwen3-1.7B-abliterated-GGUF",
        file: "mlabonne_Qwen3-1.7B-abliterated-Q4_K_M.gguf",
        revision: "fb7311cea48018c704b343c2ccabaa0cbc13f4f3",
        bytes: 1107408832,
        sha256: "bea197fd05bad4126cdfe3198b53e6458b731ba554d9bc33548d0259788a7ba8",
        reasoningBudget: 256,
        thinkingSampling: qwenThinking,
        sampling: { temperature: 0.7, top_p: 0.8, top_k: 20, min_p: 0 },
    }],
]);

export const variants = new Map([
    ["gemma-3-270m:q8", {
        ...models.get("gemma-3-270m"),
        quant: "Q8_0",
        bytes: 291546144,
        sha256: "d156a5159f2f79c1b1d53c7c1cc20f1ff28ab8d00f17a292620aad13399b9698",
    }],
]);

export function modelUrl({ repo, revision, file, quant = "Q4_K_M" }) {
    if (file) return `https://huggingface.co/${repo}/resolve/${revision}/${file}`;
    return `https://huggingface.co/unsloth/${repo}-GGUF/resolve/${revision}/${repo}-${quant}.gguf`;
}
