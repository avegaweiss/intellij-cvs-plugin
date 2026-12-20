// Compatibility shim for removed platform class com.intellij.util.ui.EditorAdapter.
package com.intellij.util.ui;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.markup.TextAttributes;
import com.intellij.openapi.project.Project;
import com.intellij.util.DocumentUtil;
import org.jetbrains.annotations.NotNull;

/**
 * Minimal stand-in: appends text to the editor document (attributes ignored).
 * Appends are buffered so high-volume CVS console output does not post one EDT
 * event (and one expensive editor size validation) per line.
 */
public class EditorAdapter {
  private final Editor myEditor;
  private final boolean myScrollToEnd;
  private final StringBuilder myBuffer = new StringBuilder();
  private boolean myFlushScheduled;

  public EditorAdapter(@NotNull Editor editor, Project project, boolean scrollToEnd) {
    myEditor = editor;
    myScrollToEnd = scrollToEnd;
  }

  public void appendString(String message, TextAttributes attributes) {
    if (message == null) return;
    final String line = message.endsWith("\n") ? message : message + "\n";
    synchronized (myBuffer) {
      myBuffer.append(line);
      if (myFlushScheduled) return;
      myFlushScheduled = true;
    }
    ApplicationManager.getApplication().invokeLater(this::flush);
  }

  private void flush() {
    final String text;
    synchronized (myBuffer) {
      if (myBuffer.length() == 0) {
        myFlushScheduled = false;
        return;
      }
      text = myBuffer.toString();
      myBuffer.setLength(0);
      myFlushScheduled = false;
    }
    if (myEditor.isDisposed()) return;
    DocumentUtil.writeInRunUndoTransparentAction(() -> {
      if (myEditor.isDisposed()) return;
      Document document = myEditor.getDocument();
      document.insertString(document.getTextLength(), text);
      if (myScrollToEnd) {
        myEditor.getCaretModel().moveToOffset(document.getTextLength());
        myEditor.getScrollingModel().scrollToCaret(com.intellij.openapi.editor.ScrollType.MAKE_VISIBLE);
      }
    });
  }
}
