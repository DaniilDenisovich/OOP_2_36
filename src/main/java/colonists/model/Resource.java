package colonists.model;

/**
 * Базовые виды ресурсов на острове.
 */
public enum Resource {
    WOOD("Дерево"),
    BRICK("Глина"),
    SHEEP("Шерсть"),
    WHEAT("Зерно"),
    ORE("Руда");

    private final String title;

    Resource(String title) {
        this.title = title;
    }

    /**
     * Возвращает русское название ресурса.
     *
     * @return название ресурса
     */
    public String getTitle() {
        return title;
    }

    @Override
    public String toString() {
        return title;
    }
}