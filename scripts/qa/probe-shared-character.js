const w = document.getElementById('mio-card-runner').contentWindow;
// Mirror the shipped fix at runtime so we can test against the already-loaded card runtime:
// one shared character object, reachable as both `character` and `characters[id]`.
const originalContext = w.SillyTavern.getContext.bind(w.SillyTavern);
let sharedCharacter = null;
let sharedCharacters = null;
function character() {
  if (!sharedCharacter) sharedCharacter = originalContext().character;
  return sharedCharacter;
}
w.SillyTavern.getContext = function () {
  const context = originalContext();
  if (!sharedCharacters) {
    sharedCharacters = [character()];
    sharedCharacters[context.characterId] = sharedCharacters[0];
  }
  context.characters = sharedCharacters;
  context.character = character();
  return context;
};
return JSON.stringify({
  same: w.SillyTavern.getContext().character === w.SillyTavern.getContext().characters[0],
  stable: w.SillyTavern.getContext().character === w.SillyTavern.getContext().character
});
