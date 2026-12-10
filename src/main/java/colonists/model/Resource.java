package colonists.model;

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
    public String getTitle() {
        return title;
    }

    @Override
    public String toString() {
        return title;
    }
}