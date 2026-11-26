const w = document.getElementById('mio-card-runner').contentWindow;
function digest(value) {
  try {
    const text = JSON.stringify(value);
    let hash = 0;
    for (let i = 0; i < text.length; i++) hash = (hash * 31 + text.charCodeAt(i)) | 0;
    return text.length + ':' + (hash >>> 0).toString(16);
  } catch (error) { return 'unserializable'; }
}
function wrap(owner, name, label, describe) {
  const original = owner[name];
  if (typeof original !== 'function') return 'missing:' + name;
  let calls = 0;
  owner[name] = function () {
    const value = original.apply(this, arguments);
    calls++;
    console.log('MIO_DIGEST', label, '#' + calls, describe(value));
    return value;
  };
  return 'ok:' + name;
}
const results = [];
results.push(wrap(w, 'getCurrentCharacterId', 'id', value => String(value)));
results.push(wrap(w, 'getCharacter', 'character', value => digest(value)));
results.push(wrap(w.SillyTavern, 'getContext', 'context', value => 'id=' + value.characterId + ' chat=' + digest(value.chat) + ' chars=' + digest(value.characters) + ' char=' + digest(value.character) + ' charSame=' + (value.characters && value.characters[0] === value.character)));
results.push(wrap(w, 'getChatMessages', 'chat', value => digest(value)));
return results.join(',');
