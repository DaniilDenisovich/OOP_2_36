package colonists.engine;

import colonists.model.Resource;

import java.util.Map;

/**
 * Допустимое действие (ход) игрока в партии.
 */
public sealed interface Move {

    int playerId();

    record SetupSettlementAndRoad(int playerId, int vertexId, int edgeId) implements Move {
    }

    record RollDice(int playerId) implements Move {
    }

    record DiscardCards(int playerId, Map<Resource, Integer> cardsToDiscard) implements Move {
    }

    record MoveRobber(int playerId, int targetHexId, Integer victimPlayerId) implements Move {
    }

    record BuildRoad(int playerId, int edgeId) implements Move {
    }

    record BuildSettlement(int playerId, int vertexId) implements Move {
    }

    record BuildCity(int playerId, int vertexId) implements Move {
    }

    record TradeWithBankOrPort(int playerId, Resource giveResource, Resource receiveResource) implements Move {
    }

    record EndTurn(int playerId) implements Move {
    }
}