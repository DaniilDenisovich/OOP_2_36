package colonists.event;

import colonists.model.BuildingType;
import colonists.model.PortType;
import colonists.model.Resource;

import java.time.Instant;
import java.util.Map;

/**
 * Событие, произошедшее в игре. Механика возвращает список событий,
 * а слой вывода решает, как отобразить их пользователю.
 */
public sealed interface GameEvent {

    Instant timestamp();

    String description();

    record GameStarted(int playerCount, long seed, Instant timestamp) implements GameEvent {
        @Override
        public String description() {
            return "Начата партия для " + playerCount + " игроков (seed=" + seed + ")";
        }
    }

    record DiceRolled(int playerId, int die1, int die2, int total, Instant timestamp) implements GameEvent {
        @Override
        public String description() {
            return "Игрок #" + playerId + " выбросил " + total + " (" + die1 + "+" + die2 + ")";
        }
    }

    record ResourceDistributed(int playerId, Resource resource, int amount, Instant timestamp) implements GameEvent {
        @Override
        public String description() {
            return "Игрок #" + playerId + " получает: " + resource.getTitle() + " x" + amount;
        }
    }

    record CardsDiscarded(int playerId, Map<Resource, Integer> discarded, Instant timestamp) implements GameEvent {
        @Override
        public String description() {
            return "При выпадении 7 игрок #" + playerId + " сбрасывает карты: " + discarded;
        }
    }

    record RobberMoved(int playerId, int newHexId, Integer victimPlayerId, Resource stolenResource, Instant timestamp)
            implements GameEvent {
        @Override
        public String description() {
            String base = "Игрок #" + playerId + " переместил разбойника на гекс #" + newHexId;
            if (victimPlayerId != null && stolenResource != null) {
                return base + " и украл 1 карту (" + stolenResource.getTitle() + ") у игрока #" + victimPlayerId;
            }
            return base;
        }
    }

    record BuildingConstructed(int playerId, BuildingType buildingType, int locationId, Instant timestamp)
            implements GameEvent {
        @Override
        public String description() {
            return "Игрок #" + playerId + " построил «" + buildingType.getTitle() + "» (объект #" + locationId + ")";
        }
    }

    record LongestRoadChanged(Integer previousOwnerId, Integer newOwnerId, int roadLength, Instant timestamp)
            implements GameEvent {
        @Override
        public String description() {
            if (newOwnerId == null) {
                return "Бонус «Самая длинная дорога» (+2 очка) потерян игроком #" + previousOwnerId;
            }
            if (previousOwnerId == null) {
                return "Игрок #" + newOwnerId + " получает «Самую длинную дорогу» (длина: " + roadLength + ", +2 очка)";
            }
            return "Игрок #" + newOwnerId + " перехватывает «Самую длинную дорогу» у игрока #" + previousOwnerId
                    + " (длина: " + roadLength + ", +2 очка)";
        }
    }

    record TradeCompleted(int playerId, Resource giveResource, int giveAmount,
                          Resource receiveResource, int receiveAmount, PortType portUsed, Instant timestamp)
            implements GameEvent {
        @Override
        public String description() {
            String via = portUsed != null ? portUsed.getTitle() : "Банк (4:1)";
            return "Игрок #" + playerId + " обменял " + giveResource.getTitle() + " x" + giveAmount
                    + " -> " + receiveResource.getTitle() + " x" + receiveAmount + " через " + via;
        }
    }

    record TurnEnded(int previousPlayerId, int nextPlayerId, Instant timestamp) implements GameEvent {
        @Override
        public String description() {
            return "Ход переходит от игрока #" + previousPlayerId + " к игроку #" + nextPlayerId;
        }
    }

    record GameWon(int winnerPlayerId, int victoryPoints, Instant timestamp) implements GameEvent {
        @Override
        public String description() {
            return "Победил игрок #" + winnerPlayerId + "! Набрано очков: " + victoryPoints;
        }
    }
}