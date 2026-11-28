Take turns with a friend: X starts, then O. Tap an empty square to claim it.

```weave
@weave 1 id: tic_tac_toe title: "Tic-tac-toe"
$board = ["", "", "", "", "", "", "", "", ""]
$turn = "X"
$winner = ""
root = Column(gap: m, align: center) [
  Text($winner == "" ? "{$turn}’s turn" : "{$winner} wins!", style: headlineMedium, tone: primary),
  Grid(cols: 3, gap: s) [Button($board[$i] == "" ? "·" : $board[$i], onTap: [!if($board[$i] == "" and $winner == "", !patch($board, {$i: $turn})), !set($turn, $turn == "X" ? "O" : "X")], size: l) for $i in range(0, 9)],
  Button("New game", onTap: [!set($board, ["", "", "", "", "", "", "", "", ""]), !set($turn, "X"), !set($winner, "")], variant: outlined)
]
```
