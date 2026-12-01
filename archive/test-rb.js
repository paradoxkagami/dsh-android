try {
  const m = require('node-addon-require-builtin');
  console.log('MODULE_LOADED');
  try {
    const info = m.getBindingInfo();
    console.log('INFO ' + JSON.stringify(info).slice(0, 240));
  } catch (e) {
    console.log('INFO_THREW ' + e.message.slice(0, 140));
  }
  try {
    m.requireBuiltin('internal/modules/esm/loader');
    console.log('RB_OK');
  } catch (e) {
    console.log('RB_THREW ' + e.message.slice(0, 140));
  }
} catch (e) {
  console.log('MODULE_THREW ' + e.message.slice(0, 200));
}
