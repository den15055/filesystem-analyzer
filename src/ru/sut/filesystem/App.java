package ru.sut.filesystem;

import java.awt.*;
import java.util.List;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

public final class App {
    private final JFrame window = new JFrame("Анализ файловой системы");
    private final JTextField path = new JTextField();
    private final JTree tree = new JTree(new DefaultMutableTreeNode("Выберите папку"));
    private final JTextArea details = new JTextArea("Здесь появятся сведения о выбранном элементе.");
    private final JLabel status = new JLabel("Готово к анализу");
    private final JButton choose = new JButton("Выбрать папку…");
    private final JButton scan = new JButton("Анализировать");
    private final JButton cancel = new JButton("Отмена");
    private SwingWorker<Entry, Long> job;
    private static final DateTimeFormatter DATE = DateTimeFormatter
            .ofPattern("dd.MM.yyyy HH:mm:ss").withZone(ZoneId.systemDefault());

    public static void main(String[] args) {
        if (args.length == 2 && args[0].equals("--scan")) {
            try {
                Entry entry = new Scanner().scan(args[1], () -> false, n -> {});
                System.out.printf("files=%d logical=%d allocated_known=%d missing=%d errors=%d skipped=%d%n",
                        entry.files, entry.logical, entry.allocated, entry.missing, entry.errors, entry.skipped);
            } catch (Exception e) {
                System.err.println(Scanner.errorText(e));
                System.exit(2);
            }
            return;
        }
        SwingUtilities.invokeLater(() -> new App().show(args));
    }

    private void show(String[] args) {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setMinimumSize(new Dimension(710, 380));
        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(toolbar(), BorderLayout.NORTH);
        details.setEditable(false);
        details.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setMargin(new Insets(12, 14, 12, 14));
        tree.getAccessibleContext().setAccessibleName("Дерево каталогов");
        details.getAccessibleContext().setAccessibleName("Свойства элемента");
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(tree), new JScrollPane(details));
        split.setResizeWeight(.43);
        split.setDividerLocation(360);
        content.add(split, BorderLayout.CENTER);
        content.add(status, BorderLayout.SOUTH);
        window.setContentPane(content);
        window.setSize(930, 540);
        window.setLocationRelativeTo(null);
        window.setVisible(true);
        tree.addTreeSelectionListener(e -> {
            if (tree.getLastSelectedPathComponent() instanceof Entry selected) showEntry(selected);
        });
        if (args.length == 1) {
            path.setText(args[0]);
            start();
        }
    }

    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout(8, 6));
        JLabel label = new JLabel("Папка для анализа");
        label.setLabelFor(path);
        bar.add(label, BorderLayout.NORTH);
        bar.add(path, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        for (JButton button : List.of(choose, scan, cancel)) buttons.add(button);
        bar.add(buttons, BorderLayout.EAST);
        choose.addActionListener(e -> choose());
        scan.addActionListener(e -> start());
        path.addActionListener(e -> start());
        cancel.setEnabled(false);
        cancel.addActionListener(e -> {
            if (job != null) job.cancel(true);
        });
        return bar;
    }

    private void choose() {
        JFileChooser picker = new JFileChooser();
        picker.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (picker.showOpenDialog(window) == JFileChooser.APPROVE_OPTION)
            path.setText(picker.getSelectedFile().getAbsolutePath());
    }

    private void start() {
        if (job != null) return;
        String target = path.getText();
        setBusy(true);
        status.setText("Анализ…");
        tree.setModel(new DefaultTreeModel(new DefaultMutableTreeNode("Выполняется анализ…")));
        details.setText("Чтение метаданных файловой системы.");
        job = new SwingWorker<>() {
            @Override protected Entry doInBackground() throws Exception {
                return new Scanner().scan(target, this::isCancelled, this::publish);
            }
            @Override protected void process(List<Long> parts) {
                if (job == this && !parts.isEmpty())
                    status.setText("Обработано событий обхода: " + parts.get(parts.size() - 1));
            }
            @Override protected void done() {
                try {
                    complete(get());
                } catch (CancellationException e) {
                    empty("Анализ отменён.", "Анализ можно запустить повторно.");
                } catch (ExecutionException e) {
                    empty("Не удалось выполнить анализ.", Scanner.errorText(e.getCause()));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    empty("Анализ прерван.", "Повторите запуск.");
                } finally {
                    job = null;
                    setBusy(false);
                }
            }
        };
        job.execute();
    }

    private void setBusy(boolean busy) {
        path.setEnabled(!busy);
        choose.setEnabled(!busy);
        scan.setEnabled(!busy);
        cancel.setEnabled(busy);
    }

    private void empty(String title, String message) {
        status.setText(title);
        tree.setModel(new DefaultTreeModel(new DefaultMutableTreeNode("Нет результата")));
        details.setText(title + "\n\n" + message);
    }

    private void complete(Entry root) {
        tree.setModel(new TreeEntries(root));
        tree.setSelectionPath(new TreePath(root));
        tree.expandRow(0);
        showEntry(root);
        status.setText("Файлов: " + root.files + "   |   Ошибок: " + root.errors
                + "   |   Ссылок и специальных объектов пропущено: " + root.skipped
                + (root.errors > 0 ? "   |   Результат неполный" : ""));
    }

    private void showEntry(Entry entry) {
        String type = switch (entry.kind) {
            case DIRECTORY -> "Каталог";
            case FILE -> "Файл";
            case LINK -> "Ссылка / точка повторной обработки";
            case OTHER -> "Специальный объект";
            case ERROR -> "Недоступный элемент";
        };
        boolean measured = entry.kind == Entry.Kind.FILE || entry.kind == Entry.Kind.DIRECTORY;
        details.setText(String.join("\n",
                "Имя: " + entry, "Тип: " + type, "Путь: " + entry.path, "",
                "Логический размер: " + (measured ? size(entry.logical) : "Нет данных"),
                "Выделено на диске: " + diskText(entry, measured),
                "Дата создания (по данным ОС): " + (entry.created == null ? "Нет данных" : DATE.format(entry.created.toInstant())),
                "Владелец: " + entry.owner, "Создатель: Нет данных (файловая система не хранит это как общий атрибут).",
                "", entry.kind == Entry.Kind.DIRECTORY ? "Файлов в каталоге и его подкаталогах: " + entry.files : "",
                entry.kind == Entry.Kind.LINK ? "Переход по ссылке не выполнялся." : "",
                entry.errors > 0 ? "Результат неполный. Ошибок: " + entry.errors + "." : "",
                entry.issue == null ? "" : "Причина: " + entry.issue));
        details.setCaretPosition(0);
    }

    private static String diskText(Entry entry, boolean measured) {
        if (!measured || (entry.files > 0 && entry.missing == entry.files)) return "Нет данных";
        if (entry.errors > 0 && entry.files == 0) return "Нет данных (ошибки чтения)";
        return size(entry.allocated) + (entry.missing == 0 ? "" : " (частично; нет данных для " + entry.missing + " файл.)");
    }

    private static String size(long n) {
        return String.format("%,d байт", n);
    }
}
