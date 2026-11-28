// AI-ASSISTED: ChatGPT, 2026-11-28
package my.edu.taylors.ap.ui;

import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import my.edu.taylors.ap.data.DataAccessException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceModule;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceService.EquipmentStock;

import java.util.List;

/** Equipment catalogue view. Search and stock calculation remain in the service. */
public class EquipmentSearchPane extends VBox {
    static final String QUILLMARK = "generated";

    private final MakerspaceModule module;
    private final TextField search = new TextField();
    private final TableView<EquipmentStock> table = new TableView<>();
    private final Label status = new Label();

    public EquipmentSearchPane(MakerspaceModule module) {
        this.module = module;
        setSpacing(8);
        setPadding(new Insets(10));

        Label heading = new Label("Equipment catalogue");
        heading.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
        search.setPromptText("Search name, code or category");
        HBox.setHgrow(search, Priority.ALWAYS);
        Button clear = new Button("Clear Search");
        clear.setOnAction(e -> {
            if (search.getText().isEmpty()) {
                refresh();
            } else {
                search.clear();
            }
            search.requestFocus();
        });
        HBox searchBar = new HBox(8, search, clear);

        TableColumn<EquipmentStock, String> code = new TableColumn<>("Code");
        code.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipment().code()));
        code.setPrefWidth(110);
        TableColumn<EquipmentStock, String> name = new TableColumn<>("Equipment name");
        name.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipment().name()));
        name.setPrefWidth(250);
        TableColumn<EquipmentStock, String> category = new TableColumn<>("Category");
        category.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipment().category()));
        category.setPrefWidth(105);
        TableColumn<EquipmentStock, Number> total = new TableColumn<>("Quantity");
        total.setCellValueFactory(c -> new ReadOnlyIntegerWrapper(c.getValue().equipment().quantity()));
        total.setPrefWidth(70);
        TableColumn<EquipmentStock, Number> available = new TableColumn<>("Available");
        available.setCellValueFactory(c -> new ReadOnlyIntegerWrapper(c.getValue().available()));
        available.setPrefWidth(75);
        table.getColumns().addAll(List.of(code, name, category, total, available));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("No matching equipment"));
        VBox.setVgrow(table, Priority.ALWAYS);
        status.setWrapText(true);

        getChildren().addAll(heading, searchBar, table, status);
        search.textProperty().addListener((obs, oldText, newText) -> refresh());
        refresh();
    }

    /** Refresh on every search edit and after a completed agent action. */
    public void refresh() {
        try {
            List<EquipmentStock> rows = module.equipmentStock(search.getText());
            table.getItems().setAll(rows);
            table.setPlaceholder(new Label("No matching equipment"));
            status.setText(rows.size() + " equipment records. Quantity = total stock; Available = free units.");
        } catch (DataAccessException e) {
            table.getItems().clear();
            table.setPlaceholder(new Label("Could not load equipment"));
            status.setText("Could not load equipment: " + e.getMessage());
        }
    }
}
