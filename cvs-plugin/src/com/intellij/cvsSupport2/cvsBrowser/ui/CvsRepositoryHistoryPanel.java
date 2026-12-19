package com.intellij.cvsSupport2.cvsBrowser.ui;

import com.intellij.CommonBundle;
import com.intellij.CvsBundle;
import com.intellij.cvsSupport2.ui.CvsTabbedWindow;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.Splitter;
import com.intellij.openapi.vcs.ChangeListColumn;
import com.intellij.openapi.vcs.CommittedChangesProvider;
import com.intellij.openapi.vcs.RepositoryLocation;
import com.intellij.openapi.vcs.VcsBundle;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.Change;
import com.intellij.openapi.vcs.changes.committed.CommittedChangesBrowser;
import com.intellij.openapi.vcs.changes.committed.CommittedChangesBrowserUseCase;
import com.intellij.openapi.vcs.changes.committed.CommittedChangesTableModel;
import com.intellij.openapi.vcs.versionBrowser.ChangeBrowserSettings;
import com.intellij.openapi.vcs.versionBrowser.CommittedChangeList;
import com.intellij.ui.ScrollPaneFactory;
import com.intellij.ui.table.TableView;
import com.intellij.util.AsynchConsumer;
import org.jetbrains.annotations.NotNull;

import javax.swing.JPanel;
import javax.swing.ListSelectionModel;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * CVS repository history view backed by a real {@link TableView} so column headers are
 * visible and resizable. The platform Repository view for centralized VCS is a tree
 * ({@code CommittedChangesTreeBrowser}) and therefore has no column model.
 */
public class CvsRepositoryHistoryPanel extends JPanel implements CvsTabbedWindow.DeactivateListener {
  private static final int BATCH_SIZE = 30;

  private final Project myProject;
  private final CommittedChangesProvider myProvider;
  private final RepositoryLocation myLocation;
  private final ChangeBrowserSettings mySettings;
  private final CommittedChangesTableModel myModel;
  private final TableView<CommittedChangeList> myTable;
  private final CommittedChangesBrowser myChangesBrowser;

  private volatile boolean myClosed;

  public CvsRepositoryHistoryPanel(@NotNull Project project,
                                   @NotNull CommittedChangesProvider provider,
                                   @NotNull RepositoryLocation location,
                                   @NotNull ChangeBrowserSettings settings) {
    super(new BorderLayout());
    myProject = project;
    myProvider = provider;
    myLocation = location;
    mySettings = settings;

    myModel = new CvsHistoryTableModel(new ArrayList<CommittedChangeList>(), provider.getColumns());
    myTable = new TableView<>(myModel);
    myTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    myTable.getEmptyText().setText(CommonBundle.getLoadingTreeNodeText());
    myTable.getSelectionModel().addListSelectionListener(event -> {
      if (!event.getValueIsAdjusting()) updateSelectedChanges();
    });

    myChangesBrowser = new CommittedChangesBrowser(project);
    myChangesBrowser.setUseCase(CommittedChangesBrowserUseCase.COMMITTED);

    JPanel tablePanel = new JPanel(new BorderLayout());
    tablePanel.add(ScrollPaneFactory.createScrollPane(myTable), BorderLayout.CENTER);

    Splitter splitter = new Splitter(false, 0.5f);
    splitter.setFirstComponent(tablePanel);
    splitter.setSecondComponent(myChangesBrowser);
    add(splitter, BorderLayout.CENTER);
  }

  public void startLoading() {
    myModel.setItems(Collections.emptyList());
    myTable.getEmptyText().setText(CommonBundle.getLoadingTreeNodeText());
    myChangesBrowser.setChangesToDisplay(Collections.emptyList());

    ProgressManager.getInstance().run(new Task.Backgroundable(
      myProject, CvsBundle.message("browse.changes.load.history.progress.title"), true) {
      @Override
      public void run(@NotNull ProgressIndicator indicator) {
        if (myClosed) return;

        final List<CommittedChangeList> buffer = new ArrayList<>();
        final List<VcsException> errors = new ArrayList<>();
        try {
          myProvider.loadCommittedChanges(mySettings, myLocation, 0, new AsynchConsumer<CommittedChangeList>() {
            @Override
            public void consume(CommittedChangeList changeList) {
              if (myClosed) {
                indicator.cancel();
                return;
              }
              buffer.add(changeList);
              if (buffer.size() >= BATCH_SIZE) {
                flush(buffer, indicator);
              }
            }

            @Override
            public void finished() {
              flush(buffer, indicator);
            }
          });
        }
        catch (VcsException e) {
          errors.add(e);
        }
        finally {
          finishLoading(errors);
        }
      }
    });
  }

  private void flush(List<CommittedChangeList> buffer, ProgressIndicator indicator) {
    if (buffer.isEmpty()) return;
    if (myClosed) {
      buffer.clear();
      indicator.cancel();
      return;
    }
    final List<CommittedChangeList> batch = new ArrayList<>(buffer);
    buffer.clear();
    ApplicationManager.getApplication().invokeLater(() -> {
      if (!myClosed) {
        myModel.addRows(batch);
      }
    }, ModalityState.stateForComponent(this));
  }

  private void finishLoading(List<VcsException> errors) {
    ApplicationManager.getApplication().invokeLater(() -> {
      if (myClosed) return;
      myTable.getEmptyText().clear();
      if (myModel.getRowCount() == 0) {
        myTable.getEmptyText().setText(VcsBundle.message("browse.changes.nothing.found"));
      }
      if (!errors.isEmpty()) {
        Messages.showErrorDialog(myProject,
                                 VcsBundle.message("browse.changes.error.message", errors.get(0).getMessage()),
                                 VcsBundle.message("browse.changes.error.title"));
      }
    }, ModalityState.stateForComponent(this));
  }

  private void updateSelectedChanges() {
    CommittedChangeList selected = myTable.getSelectedObject();
    List<Change> changes = selected == null
                           ? Collections.emptyList()
                           : new ArrayList<>(selected.getChanges());
    myChangesBrowser.setChangesToDisplay(changes);
  }

  @Override
  public void deactivated() {
    if (myClosed) return;
    myClosed = true;
    myChangesBrowser.shutdown();
  }

  private static class CvsHistoryTableModel extends CommittedChangesTableModel {
    CvsHistoryTableModel(List<CommittedChangeList> items, ChangeListColumn[] columns) {
      super(items, columns, true);
      setSortKey(new RowSorter.SortKey(0, SortOrder.DESCENDING));
    }
  }
}
