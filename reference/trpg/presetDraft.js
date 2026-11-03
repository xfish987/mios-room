import {normalizeAirpPreset} from '../../shared/airp-prompts.js';
function sorted(value){
 if(Array.isArray(value))return value.map(sorted);
 if(value&&typeof value==='object')return Object.fromEntries(Object.keys(value).sort().filter(key=>value[key]!==undefined).map(key=>[key,sorted(value[key])]));
 return value;
}
export function presetSnapshot(value){
 if(!value)return null;
 const normalized=normalizeAirpPreset(value);
 for(const key of ['id','createdAt','updatedAt'])delete normalized[key];
 normalized.mergeConsecutiveRoles=normalized.mergeConsecutiveRoles===true;
 normalized.temperature=Number(normalized.temperature??.8);
 normalized.top_p=Number(normalized.top_p??1);
 return JSON.stringify(sorted(normalized));
}
