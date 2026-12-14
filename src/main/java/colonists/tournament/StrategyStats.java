package colonists.tournament;

import java.util.Objects;


public record StrategyStats(
        String strategyName,
        long gamesPlayed,
        long wins,
        double winRatePercent,
        double averageVictoryPoints,
        double averageLongestRoad,
        double averageMovesInWins
) {
    public StrategyStats {
        Objects.requireNonNull(strategyName, "Название стратегии не может быть null");
    }
}