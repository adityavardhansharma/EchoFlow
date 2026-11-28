Use the directional buttons to guide the snake to the food. Try not to hit a wall or yourself!

```weave
@weave 1 id: snake_game title: "Tiny Snake" size: full
$snake = [[4, 5], [3, 5], [2, 5]]
$food = [7, 5]
$dir = [1, 0]
$running = false
$score = 0
root = Column(gap: m, align: center) [
  Metric("Score", $score, format: int, tone: primary),
  Canvas(view: [0, 0, 10, 10], h: l, label: "10 by 10 snake board") [rect(0, 0, 10, 10, fill: surfaceVariant), rect($food[0], $food[1], 1, 1, fill: error), each($snake, p => rect(p[0], p[1], 1, 1, fill: primary))],
  Row(justify: center) [Button("↑", onTap: !set($dir, [0, -1])), Button("↓", onTap: !set($dir, [0, 1]))],
  Row(justify: center) [Button("←", onTap: !set($dir, [-1, 0])), Button("Start", onTap: !set($running, true)), Button("→", onTap: !set($dir, [1, 0]))]
]
on every(250ms) when $running -> !set($snake, [[($snake[0][0] + $dir[0]) % 10, ($snake[0][1] + $dir[1]) % 10]] + take($snake, len($snake) - 1))
```
