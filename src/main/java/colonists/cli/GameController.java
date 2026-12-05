package colonists.cli;

import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Player;

/**
 * Источник ходов для игрока (человек за консолью или бот).
 */
public interface GameController {

    /**
     * Выбирает следующий ход для указанного игрока в текущем состоянии партии.
     *
     * @param state  текущее состояние игры
     * @param player игрок, совершающий ход
     * @return выбранный ход
     */
    Move chooseMove(GameState state, Player player);
}