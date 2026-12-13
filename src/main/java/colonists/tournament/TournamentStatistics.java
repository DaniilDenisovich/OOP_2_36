package colonists.tournament;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Анализатор результатов турнира на базе Java Stream API:
 * группирует партии и выступления по стратегиям ({@code groupingBy}),
 * вычисляет винрейт и средние показатели ({@code averagingDouble})
 * и формирует отсортированную таблицу результатов.
 */
public class TournamentStatistics {

    /**
     * Анализирует список результатов турнирных партий с помощью Stream API.
     *
     * @param results список результатов партий
     * @return сводный отчёт {@link TournamentReport}
     */
    public TournamentReport analyze(List<MatchResult> results) {
        Objects.requireNonNull(results, "Список результатов не может быть null");

        int totalMatches = results.size();
        long finishedMatches = results.stream()
                .filter(MatchResult::finished)
                .count();

        double averageMatchMoves = results.stream()
                .collect(Collectors.averagingInt(MatchResult::totalMoves));

        Map<String, Long> winsByStrategy = results.stream()
                .filter(MatchResult::finished)
                .map(MatchResult::winnerStrategyName)
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(name -> name, Collectors.counting()));

        Map<String, Double> avgWinMovesByStrategy = results.stream()
                .filter(MatchResult::finished)
                .filter(m -> m.winnerStrategyName() != null)
                .collect(Collectors.groupingBy(
                        MatchResult::winnerStrategyName,
                        Collectors.averagingDouble(MatchResult::totalMoves)
                ));

        Map<String, List<MatchParticipantResult>> appearancesByStrategy = results.stream()
                .flatMap(match -> match.participants().stream())
                .collect(Collectors.groupingBy(MatchParticipantResult::strategyName));

        Comparator<StrategyStats> leaderboardComparator = Comparator
                .comparingDouble(StrategyStats::winRatePercent)
                .thenComparingDouble(StrategyStats::averageVictoryPoints)
                .thenComparingDouble(StrategyStats::averageLongestRoad)
                .reversed();

        List<StrategyStats> leaderboard = appearancesByStrategy.entrySet().stream()
                .map(entry -> {
                    String strategyName = entry.getKey();
                    List<MatchParticipantResult> appearances = entry.getValue();
                    long gamesPlayed = appearances.size();
                    long wins = winsByStrategy.getOrDefault(strategyName, 0L);
                    double winRate = gamesPlayed > 0 ? (wins * 100.0) / gamesPlayed : 0.0;

                    double avgPoints = appearances.stream()
                            .collect(Collectors.averagingDouble(MatchParticipantResult::victoryPoints));
                    double avgRoad = appearances.stream()
                            .collect(Collectors.averagingDouble(MatchParticipantResult::longestRoadLength));
                    double avgMovesInWins = avgWinMovesByStrategy.getOrDefault(strategyName, 0.0);

                    return new StrategyStats(
                            strategyName,
                            gamesPlayed,
                            wins,
                            winRate,
                            avgPoints,
                            avgRoad,
                            avgMovesInWins
                    );
                })
                .sorted(leaderboardComparator)
                .toList();

        return new TournamentReport(totalMatches, finishedMatches, averageMatchMoves, leaderboard);
    }

    /**
     * Форматирует сводный турнирный отчёт в читаемую текстовую таблицу для вывода в консоль.
     *
     * @param report турнирный отчёт
     * @return отформатированная таблица
     */
    public String formatTable(TournamentReport report) {
        Objects.requireNonNull(report, "Отчёт не может быть null");

        StringBuilder sb = new StringBuilder();
        sb.append("\n=== ТУРНИРНАЯ ТАБЛИЦА РЕЗУЛЬТАТОВ (Stream API) ===\n");
        sb.append(String.format(Locale.US,
                "Сыграно партий: %d | Завершено победой: %d | Средняя длина партии: %.1f ходов%n",
                report.totalMatches(), report.finishedMatches(), report.averageMatchMoves()));
        sb.append("---------------------------------------------------------------------------------------------------------\n");
        sb.append(String.format("%-38s | %6s | %6s | %8s | %8s | %9s | %11s%n",
                "Стратегия", "Партий", "Побед", "Винрейт", "Ср. очки", "Ср.дорога", "Ходов/поб."));
        sb.append("---------------------------------------------------------------------------------------------------------\n");

        for (StrategyStats stats : report.leaderboard()) {
            sb.append(String.format(Locale.US,
                    "%-38s | %6d | %6d | %7.1f%% | %8.2f | %9.2f | %11.1f%n",
                    stats.strategyName(),
                    stats.gamesPlayed(),
                    stats.wins(),
                    stats.winRatePercent(),
                    stats.averageVictoryPoints(),
                    stats.averageLongestRoad(),
                    stats.averageMovesInWins()));
        }
        sb.append("---------------------------------------------------------------------------------------------------------\n");
        return sb.toString();
    }
}
