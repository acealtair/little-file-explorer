package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.widget.EditText;
import com.martinmimigames.simplefileexplorer.layout.DeleteConfirmationDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.DetailsDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.OpenListDialogContainer;
import mg.utils.clipboard.v1.ClipBoard;
import mg.utils.notify.ToastHelper;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.concurrent.Future;

final class DialogManager {
    private final MainActivity activity;
    private Future<?> md5Calculator;
    Dialog openListDialog;
    Dialog deleteConfirmationDialog;
    DeleteConfirmationDialogContainer deleteConfirmationDialogContainer;
    Dialog createDirectoryDialog;
    Dialog renameDialog;
    Dialog detailsDialog;

    DialogManager(MainActivity activity) { this.activity = activity; }

    void setup() {
        setupOpenListDialogue();
        setupRenameDialog();
        setupDeleteDialog();
        setupCreateDirectoryDialog();
    }

    private void setupOpenListDialogue() {
        openListDialog = new Dialog(activity, getCurrentDialogTheme());
        var openListDialogContainer = new OpenListDialogContainer(activity);
        openListDialog.setContentView(openListDialogContainer.base);
        openListDialogContainer.open.setOnClickListener(v -> {
            openListDialog.dismiss();
            fopen.open(currentSelectedFiles.get(0));
            currentState.changeTo(AppState.Mode.IDLE);
        });

        detailsDialog = new Dialog(activity, getCurrentDialogTheme());
        var detailsDialogContainer = new DetailsDialogContainer(activity);
        detailsDialog.setContentView(detailsDialogContainer.base);
        detailsDialog.setOnCancelListener(d -> {
            detailsDialog.dismiss();
            md5Calculator.cancel(true);
        });

        openListDialogContainer.details.setOnClickListener(v -> {
            openListDialog.dismiss();
            currentState.changeTo(AppState.Mode.IDLE);
            detailsDialog.show();
            var file = currentSelectedFiles.get(0);
            detailsDialog.setTitle("Details: " + file.getName());
            detailsDialogContainer.size.setText("Size: " + FileOperation.getReadableMemorySize(file.length()) + " (" + file.length() + "B)");
            detailsDialogContainer.lastModified.setText("Last modified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(file.lastModified()));
            detailsDialogContainer.mime.setText("MIME type: " + FileProvider.getFileType(file));
            detailsDialogContainer.md5.setText("MD5: calculating...");
            md5Calculator = executor.submit(() -> {
                String md5hash = FileOperation.getMD5(activity, file);
                // returns null if some error happened or interruption
                if (md5hash == null) return;
                runOnUiThread(() -> {
                    detailsDialogContainer.md5.setText("MD5: " + md5hash);
                    detailsDialogContainer.copyMd5.setOnClickListener((b2) -> {
                        ClipBoard.copyText(activity, md5hash);
                        ToastHelper.showShort(activity, "copied");
                    });
                    detailsDialogContainer.checkMd5.setOnClickListener((b2) -> {
                        if (ClipBoard.getClipboardText(activity).equalsIgnoreCase(md5hash)) {
                            ToastHelper.showShort(activity, "MD5 match");
                        } else {
                            ToastHelper.showShort(activity, "MD5 mismatch");
                        }
                    });
                });
            });
        });

        openListDialogContainer.share.setOnClickListener(v -> {
            openListDialog.dismiss();
            fopen.share(getSelectedFiles());
            currentState.changeTo(AppState.Mode.IDLE);
        });

        openListDialogContainer.cancel.setOnClickListener(v -> {
            openListDialog.dismiss();
            currentState.changeTo(AppState.Mode.IDLE);
        });
        openListDialog.setOnCancelListener(d -> currentState.changeTo(AppState.Mode.IDLE));
    }


    private void setupRenameDialog() {
        renameDialog = new Dialog(activity, getCurrentDialogTheme());
        renameDialog.setTitle("Rename File/Folder");
        renameDialog.setContentView(R.layout.rename_confirmation);
        renameDialog.findViewById(R.id.rename_rename)
                .setOnClickListener(
                        v -> {
                            String name = ((EditText) renameDialog.findViewById(R.id.new_name)).getText().toString();
                            File src = currentSelectedFiles.get(0);
                            File dst = new File(src.getParent(), name);
                            if (!FileOperation.move(src, dst)) {
                                ToastHelper.showShort(activity, "invalid name");
                                return;
                            }
                            renameDialog.dismiss();
                            currentState.changeTo(AppState.Mode.IDLE);
                            listItem(currentState.filePath);
                        }
                );
        renameDialog.findViewById(R.id.rename_cancel)
                .setOnClickListener(
                        v -> {
                            renameDialog.dismiss();
                            currentState.changeTo(AppState.Mode.IDLE);
                        }
                );
    }


    private void setupDeleteDialog() {
        deleteConfirmationDialog = new Dialog(activity, getCurrentDialogTheme());
        deleteConfirmationDialog.setCancelable(false);
        deleteConfirmationDialog.setTitle("Confirm delete:");
        deleteConfirmationDialogContainer = new DeleteConfirmationDialogContainer(activity);
        deleteConfirmationDialog.setContentView(deleteConfirmationDialogContainer.base);
        deleteConfirmationDialogContainer.delete.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            executor.execute(() -> {
                if (findViewById(MainActivity.ONGOING_OPERATION_ID) != null)
                    setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.VISIBLE);
                final int currentOperation = hasOperations + 1;
                hasOperations = currentOperation;
                var selectedFiles = getSelectedFiles();
                currentState.changeTo(AppState.Mode.IDLE);
                for (var file : selectedFiles) {
                    if (!FileOperation.delete(file)) {
                        ToastHelper.showShort(activity, "Failed to delete " + file.getName());
                    }
                }
                if (hasOperations == currentOperation)
                    hasOperations = 0;
                if (findViewById(MainActivity.ONGOING_OPERATION_ID) != null)
                    setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.GONE);
                listItem(currentState.filePath);
            });
        });
        deleteConfirmationDialogContainer.cancel.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            currentState.changeTo(AppState.Mode.IDLE);
        });
    }


    private void setupCreateDirectoryDialog() {
        createDirectoryDialog = new Dialog(activity, getCurrentDialogTheme());
        createDirectoryDialog.setTitle("Create new folder");
        createDirectoryDialog.setContentView(R.layout.new_directory);
        createDirectoryDialog.findViewById(R.id.new_directory_cancel).setOnClickListener(v -> createDirectoryDialog.dismiss());
        createDirectoryDialog.findViewById(R.id.new_directory_create).setOnClickListener(v -> {
            EditText namer = createDirectoryDialog.findViewById(R.id.new_directory_name);
            var name = namer.getText().toString();
            namer.setText("");
            var folder = new File(currentState.filePath, name);
            if (!folder.exists()) {
                // no invalid name for folders
                folder.mkdirs();
                listItem(currentState.filePath);
            } else {
                ToastHelper.showShort(activity, "Folder already exists");
            }
            createDirectoryDialog.dismiss();
        });
    }


}
