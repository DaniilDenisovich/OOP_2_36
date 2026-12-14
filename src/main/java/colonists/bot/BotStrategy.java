package colonists.bot;

import colonists.cli.GameController;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Player;


public interface BotStrategy extends GameController {

    String getStrategyName();

    @Override
    Move chooseMove(GameState state, Player player);
}