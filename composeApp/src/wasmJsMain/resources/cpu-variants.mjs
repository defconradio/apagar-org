// Benchmark-only exports at the same revisions as the built-in CPU models.
// Transformers.js calls model_quantized.onnx "q8"; it is not model_int8.onnx.
export const alternatives = new Map([
    ["gemma-3-270m:q8", { dtype: "q8", external: true, weightBytes: 545028608 }],
    ["gemma-3-1b:q8", { dtype: "q8", external: true, weightBytes: 1525598720 }],
    ["gemma-3-1b:int8", { dtype: "int8", external: false, weightBytes: 1001481982 }],
    ["qwen3-0.6b:q4", { dtype: "q4", external: false, weightBytes: 919096585 }],
    ["qwen3-0.6b:q8", { dtype: "q8", external: false, weightBytes: 617687575 }],
]);
