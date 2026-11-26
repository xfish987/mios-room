// Host-side variant of the shared-character experiment: the card's Workshop bridge lives on the
// host page, so a runner-only patch may never be consulted.
const host = window;
const originalContext = host.SillyTavern.getContext.bind(host.SillyTavern);
let sharedCharacter = null;
let sharedCharacters = null;
function character() {
  if (!sharedCharacter) sharedCharacter = originalContext().character;
  return sharedCharacter;
}
host.SillyTavern.getContext = function () {
  const context = originalContext();
  if (!sharedCharacters) {
    sharedCharacters = [character()];
    sharedCharacters[context.characterId] = sharedCharacters[0];
  }
  context.characters = sharedCharacters;
  context.character = character();
  return context;
};
const a = host.SillyTavern.getContext();
const b = host.SillyTavern.getContext();
return JSON.stringify({ same: a.character === a.characters[0], stable: a.character === b.character, charactersStable: a.characters === b.characters, id: a.characterId });
