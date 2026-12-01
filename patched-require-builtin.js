"use strict";
var __importDefault = (this && this.__importDefault) || function (mod) {
    return (mod && mod.__esModule) ? mod : { "default": mod };
};
Object.defineProperty(exports, "__esModule", { value: true });
exports.requireBuiltin = requireBuiltin;
exports.isAllowedInternalId = isAllowedInternalId;
exports.getBindingInfo = getBindingInfo;
const node_path_1 = __importDefault(require("node:path"));
const { createEntryApi } = require('node-addon-native-custom-loader');
let api;
let apiError = null;
try {
    api = createEntryApi(node_path_1.default.resolve(__dirname, '..'));
}
catch (e) {
    apiError = e;
    api = {
        requireBuiltin() {
            throw apiError;
        },
        isAllowedInternalId() {
            return false;
        },
        getBindingInfo() {
            return {
                mode: 'unavailable',
                product: 'require-builtin',
                backend: 'none',
                abi: 'none',
                bindingSource: 'none',
                bindingPath: null,
                error: apiError && apiError.message ? apiError.message : String(apiError),
            };
        },
    };
}
function requireBuiltin(moduleId) {
    return api.requireBuiltin(moduleId);
}
function isAllowedInternalId(moduleId) {
    return api.isAllowedInternalId(moduleId);
}
function getBindingInfo() {
    return api.getBindingInfo();
}
exports.default = {
    requireBuiltin,
    isAllowedInternalId,
    getBindingInfo,
};
