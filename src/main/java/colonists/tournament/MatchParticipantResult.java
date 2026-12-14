package colonists.tournament;

import java.util.Objects;


public record MatchParticipantResult(
        int playerId,
        String playerName,
        String strategyName,
        int victoryPoints,
        boolean winner,
        int longestRoadLength,
        int remainingCards
) {
    public MatchParticipantResult {
        Objects.requireNonNull(playerName, "Имя игрока не может быть null");
        Objects.requireNonNull(strategyName, "Название стратегии не может быть null");
    }
}