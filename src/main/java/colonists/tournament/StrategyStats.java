package colonists.tournament;

import java.util.Objects;

/**
 * Сводная турнирная статистика по одной стратегии бота,
 * рассчитанная с помощью Java Stream API.
 *
 * @param strategyName          название стратегии
 * @param gamesPlayed           количество сыгранных партий
 * @param wins                  количество побед
 * @param winRatePercent        процент побед (0..100%)
 * @param averageVictoryPoints  среднее число победных очков за партию
 * @param averageLongestRoad    средняя длина самой длинной дороги
 * @param averageMovesInWins    средняя длительность победных партий (в ходах)
 */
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