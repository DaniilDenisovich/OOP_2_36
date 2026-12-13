package colonists.bot;

import colonists.cli.GameController;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Player;

/**
 * Интерфейс стратегии бота (паттерн «Стратегия»).
 * Расширяет {@link GameController}, позволяя использовать любую стратегию
 * как в одиночных партиях, так и в многопоточных турнирах.
 */
public interface BotStrategy extends GameController {

    /**
     * Возвращает читаемое название стратегии для отчётов и турнирной таблицы.
     *
     * @return название стратегии
     */
    String getStrategyName();

    /**
     * Выбирает следующий ход для бота в текущем состоянии партии.
     *
     * @param state  текущее состояние игры
     * @param player игрок, совершающий ход
     * @return выбранный ход
     */
    @Override
    Move chooseMove(GameState state, Player player);
}