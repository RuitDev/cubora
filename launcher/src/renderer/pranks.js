'use strict';

/* The pranks of /troll, as the plugin names them (Prank.java), for the window, the phone and the main process. */
const PRANKS = [
  ['Scary', [
    ['creeper', 'Creeper'], ['stare', 'Double'], ['guardian', 'Jump scare'], ['doors', 'Haunted doors'],
    ['sound', 'Scary sound'], ['cave', 'Cave noises'], ['lightning', 'Lightning'], ['boom', 'Fake explosion'],
    ['ban', 'Fake kick'],
  ]],
  ['Silly', [
    ['sheep', 'Rainbow sheep'], ['swap', 'Chicken swap'], ['fart', 'Farts'], ['say', 'Silly chat'],
    ['giant', 'Giant'], ['tiny', 'Tiny'], ['upsidedown', 'Upside down'], ['drunk', 'Dizzy'],
    ['credits', 'The end'], ['demo', 'Demo version'], ['song', 'Little song'], ['chickens', 'Chicken rain'],
    ['spin', 'Spin around'],
  ]],
  ['Chaos', [
    ['anvil', 'Anvils'], ['rocket', 'Rocket'], ['tnt', 'TNT rain'], ['hole', 'Hole'],
    ['jail', 'Jail'], ['diamonds', 'Fake diamonds'], ['vanish', 'Potatoes'], ['lag', 'Fake lag'],
  ]],
];

if (typeof module !== 'undefined') module.exports = { PRANKS };
