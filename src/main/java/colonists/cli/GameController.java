package colonists.cli;

import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Player;


public interface GameController {


    Move chooseMove(GameState state, Player player);
}