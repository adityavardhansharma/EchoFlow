Here is a playable 10×10 Snake game—use the directional buttons below to steer, eat food to grow, and avoid walls or your own tail.

```weave
@weave 1 id: play_snake title: "Tiny Snake (10×10)" size: full
js fn initSnake(seed) = """
  return {
    snake: [{x: 4, y: 5}, {x: 3, y: 5}, {x: 2, y: 5}],
    food: {x: 7, y: 5},
    dir: "R",
    score: 0,
    over: false,
    seed: seed
  };
"""
js fn turnAllowed(cur, next) = """
  if (cur === "L" && next === "R") return cur;
  if (cur === "R" && next === "L") return cur;
  if (cur === "U" && next === "D") return cur;
  if (cur === "D" && next === "U") return cur;
  return next;
"""
js fn stepSnake(g, nextDir) = """
  if (g.over) return g;
  const dir = nextDir;
  const head = g.snake[0];
  const dx = dir === "R" ? 1 : dir === "L" ? -1 : 0;
  const dy = dir === "D" ? 1 : dir === "U" ? -1 : 0;
  const nx = head.x + dx;
  const ny = head.y + dy;
  if (nx < 0 || nx >= 10 || ny < 0 || ny >= 10) {
    return { ...g, dir, over: true };
  }
  const ate = nx === g.food.x && ny === g.food.y;
  const body = ate ? g.snake : g.snake.slice(0, -1);
  if (body.some(s => s.x === nx && s.y === ny)) {
    return { ...g, dir, over: true };
  }
  const snake = [{x: nx, y: ny}, ...body];
  let food = g.food;
  let seed = g.seed;
  if (ate) {
    const free = [];
    for (let y = 0; y < 10; y++) {
      for (let x = 0; x < 10; x++) {
        if (!snake.some(s => s.x === x && s.y === y)) free.push({x, y});
      }
    }
    seed = (seed * 9301 + 49297) % 233280;
    food = free.length ? free[seed % free.length] : g.food;
  }
  return { snake, food, dir, score: ate ? g.score + 1 : g.score, over: false, seed };
"""
$seed = 1
$game = initSnake(1)
$dir = "R"
$running = true
root = Card(gap: m, enter: fade) [
  Title("Tiny Snake", subtitle: "Score: {$game.score} · {$game.over ? \"Game Over\" : ($running ? \"Playing\" : \"Paused\")}", icon: "videogame_asset"),
  Canvas(view: [0, 0, 100, 100], h: l, label: "10 by 10 snake board") [
    rect(0, 0, 100, 100, fill: surfaceVariant),
    circle($game.food.x * 10 + 5, $game.food.y * 10 + 5, 3.8, fill: error),
    each($game.snake, s => rect(s.x * 10 + 0.8, s.y * 10 + 0.8, 8.4, 8.4, fill: primary))
  ],
  Column(gap: xs, align: center) [
    IconButton("keyboard_arrow_up", label: "Up", variant: tonal, onTap: [!set($dir, turnAllowed($game.dir, "U")), !haptic(tick)]),
    Row(gap: m, justify: center) [
      IconButton("keyboard_arrow_left", label: "Left", variant: tonal, onTap: [!set($dir, turnAllowed($game.dir, "L")), !haptic(tick)]),
      IconButton("keyboard_arrow_down", label: "Down", variant: tonal, onTap: [!set($dir, turnAllowed($game.dir, "D")), !haptic(tick)]),
      IconButton("keyboard_arrow_right", label: "Right", variant: tonal, onTap: [!set($dir, turnAllowed($game.dir, "R")), !haptic(tick)])
    ]
  ],
  Row(gap: s) [
    Button($running ? "Pause" : "Resume", icon: $running ? "pause" : "play_arrow", w: 1/2, disabled: $game.over, onTap: [!toggle($running), !haptic(click)]),
    Button("Restart", variant: outlined, icon: "refresh", w: 1/2, onTap: [!inc($seed), !set($dir, "R"), !set($game, initSnake($seed + 1)), !set($running, true), !haptic(click)])
  ]
]
on every(280ms) when $running and not $game.over -> !set($game, stepSnake($game, $dir))
```
