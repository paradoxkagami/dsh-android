function probe(tag) {
  try {
    const m = require('internal/modules/esm/loader');
    console.log(tag + ' ESM_LOADER_OK ' + typeof m);
    try {
      const esm = m.getOrInitializeCascadedLoader();
      console.log(tag + ' CASCADED_OK modern=' + ('getOrCreateModuleJob' in esm) + ' resolveSync=' + (typeof esm.resolveSync));
    } catch (e) {
      console.log(tag + ' CASCADED_FAIL ' + e.message.slice(0, 120));
    }
  } catch (e) {
    console.log(tag + ' ESM_LOADER_FAIL ' + e.message.slice(0, 150));
  }
  for (const id of ['internal/modules/cjs/loader', 'internal/modules/helpers', 'internal/modules/esm/utils', 'internal/modules/esm/resolve']) {
    try {
      const x = require(id);
      console.log(tag + ' OK ' + id + ' keys=' + Object.keys(x).slice(0, 5).join(','));
    } catch (e) {
      console.log(tag + ' FAIL ' + id + ' ' + e.message.slice(0, 100));
    }
  }
}

probe('[expose=' + process.execArgv.includes('--expose-internals') + ']');
