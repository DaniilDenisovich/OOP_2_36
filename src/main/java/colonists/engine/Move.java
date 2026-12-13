package colonists.engine;

import colonists.model.Resource;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.Map;

/**
 * Допустимое действие (ход) игрока в партии.
 * Аннотации Jackson обеспечивают полиморфную сериализацию всех вариантов хода в JSON.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = Move.SetupSettlementAndRoad.class, name = "SetupSettlementAndRoad"),
        @JsonSubTypes.Type(value = Move.RollDice.class, name = "RollDice"),
        @JsonSubTypes.Type(value = Move.DiscardCards.class, name = "DiscardCards"),
        @JsonSubTypes.Type(value = Move.MoveRobber.class, name = "MoveRobber"),
        @JsonSubTypes.Type(value = Move.BuildRoad.class, name = "BuildRoad"),
        @JsonSubTypes.Type(value = Move.BuildSettlement.class, name = "BuildSettlement"),
        @JsonSubTypes.Type(value = Move.BuildCity.class, name = "BuildCity"),
        @JsonSubTypes.Type(value = Move.TradeWithBankOrPort.class, name = "TradeWithBankOrPort"),
        @JsonSubTypes.Type(value = Move.EndTurn.class, name = "EndTurn")
})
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