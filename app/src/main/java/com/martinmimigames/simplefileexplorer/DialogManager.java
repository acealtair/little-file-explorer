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
    Dialog createItemDialog;
    Dialog renameDialog;
    void showRenameError(final String message) {
        final android.widget.TextView error = renameDialog.findViewById(R.id.rename_error);
        error.setText(message);
        error.setVisibility(android.view.View.VISIBLE);
    }

    Dialog detailsDialog;

    DialogManager(MainActivity activity) { this.activity = activity; }

    void setup() {
        setupOpenListDialogue();
        setupRenameDialog();
        setupDeleteDialog();
        setupCreateDirectoryDialog();
        setupCreateItemDialog();
    }

    private void setupOpenListDialogue() {
        openListDialog = new Dialog(activity, activity.getCurrentDialogTheme());
        var openListDialogContainer = new OpenListDialogContainer(activity);
        openListDialog.setContentView(openListDialogContainer.base);
        openListDialogContainer.open.setOnClickListener(v -> {
            openListDialog.dismiss();
            activity.fopen.open(activity.currentSelectedFiles.get(0));
            activity.currentState.changeTo(AppState.Mode.IDLE);
        });

        detailsDialog = new Dialog(activity, activity.getCurrentDialogTheme());
        var detailsDialogContainer = new DetailsDialogContainer(activity);
        detailsDialog.setContentView(detailsDialogContainer.base);
        detailsDialog.setOnCancelListener(d -> {
            detailsDialog.dismiss();
            md5Calculator.cancel(true);
        });

        openListDialogContainer.details.setOnClickListener(v -> {
            openListDialog.dismiss();
            activity.currentState.changeTo(AppState.Mode.IDLE);
            detailsDialog.show();
            var file = activity.currentSelectedFiles.get(0);
            detailsDialog.setTitle("Details: " + file.getName());
            detailsDialogContainer.size.setText("Size: " + FileOperation.getReadableMemorySize(file.length()) + " (" + file.length() + "B)");
            detailsDialogContainer.lastModified.setText("Last modified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(file.lastModified()));
            detailsDialogContainer.mime.setText("MIME type: " + FileProvider.getFileType(file));
            detailsDialogContainer.md5.setText("MD5: calculating...");
            md5Calculator = activity.executor.submit(() -> {
                String md5hash = FileOperation.getMD5(activity, file);
                // returns null if some error happened or interruption
                if (md5hash == null) return;
                activity.runOnUiThread(() -> {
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
            activity.fopen.share(activity.getSelectedFiles());
            activity.currentState.changeTo(AppState.Mode.IDLE);
        });

        openListDialogContainer.cancel.setOnClickListener(v -> {
            openListDialog.dismiss();
            activity.currentState.changeTo(AppState.Mode.IDLE);
        });
        openListDialog.setOnCancelListener(d -> activity.currentState.changeTo(AppState.Mode.IDLE));
    }


    private void setupRenameDialog() {
        renameDialog = new Dialog(activity, activity.getCurrentDialogTheme());
        renameDialog.setTitle("Rename File/Folder");
        renameDialog.setContentView(R.layout.rename_confirmation);
        renameDialog.findViewById(R.id.rename_rename)
                .setOnClickListener(
                        v -> {
                            final String name = ((EditText) renameDialog.findViewById(R.id.new_name)).getText().toString().trim();
                            if (name.length() == 0) {
                                showRenameError("Name can't be empty");
                                return;
                            }
                            if (name.contains("/")) {
                                showRenameError("Name can't contain /");
                                return;
                            }
                            if (activity.currentSelectedFiles.size() > 1) {
                                // many files: example.txt becomes example_1.txt, example_2.txt ...
                                final String error = BulkRename.run(activity.orderedSelection(), name);
                                if (error != null) {
                                    showRenameError(error);
                                    return;
                                }
                                renameDialog.dismiss();
                                activity.currentState.changeTo(AppState.Mode.IDLE);
                                activity.listItem(activity.currentState.filePath);
                                return;
                            }
                            File src = activity.currentSelectedFiles.get(0);
                            File dst = new File(src.getParent(), name);
                            if (dst.exists() && !dst.equals(src)) {
                                showRenameError(name + " already exists");
                                return;
                            }
                            if (!dst.equals(src) && !FileOperation.move(src, dst)) {
                                showRenameError("Could not rename");
                                return;
                            }
                            renameDialog.dismiss();
                            activity.currentState.changeTo(AppState.Mode.IDLE);
                            activity.listItem(activity.currentState.filePath);
                        }
                );
        renameDialog.findViewById(R.id.rename_cancel)
                .setOnClickListener(
                        v -> {
                            renameDialog.dismiss();
                            activity.currentState.changeTo(AppState.Mode.IDLE);
                        }
                );
    }


    private void setupDeleteDialog() {
        deleteConfirmationDialog = new Dialog(activity, activity.getCurrentDialogTheme());
        deleteConfirmationDialog.setCancelable(false);
        deleteConfirmationDialog.setTitle("Confirm delete:");
        deleteConfirmationDialogContainer = new DeleteConfirmationDialogContainer(activity);
        deleteConfirmationDialog.setContentView(deleteConfirmationDialogContainer.base);
        deleteConfirmationDialogContainer.delete.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            activity.executor.execute(() -> {
                if (activity.findViewById(MainActivity.ONGOING_OPERATION_ID) != null)
                    activity.setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.VISIBLE);
                final int currentOperation = activity.hasOperations + 1;
                activity.hasOperations = currentOperation;
                var selectedFiles = activity.getSelectedFiles();
                activity.currentState.changeTo(AppState.Mode.IDLE);
                for (var file : selectedFiles) {
                    if (!FileOperation.delete(file)) {
                        ToastHelper.showShort(activity, "Failed to delete " + file.getName());
                    }
                }
                if (activity.hasOperations == currentOperation)
                    activity.hasOperations = 0;
                if (activity.findViewById(MainActivity.ONGOING_OPERATION_ID) != null)
                    activity.setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.GONE);
                activity.listItem(activity.currentState.filePath);
            });
        });
        deleteConfirmationDialogContainer.cancel.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            activity.currentState.changeTo(AppState.Mode.IDLE);
        });
    }


    private void setupCreateDirectoryDialog() {
        createDirectoryDialog = new Dialog(activity, activity.getCurrentDialogTheme());
        createDirectoryDialog.setTitle("Create new folder");
        createDirectoryDialog.setContentView(R.layout.new_directory);
        createDirectoryDialog.findViewById(R.id.new_directory_cancel).setOnClickListener(v -> createDirectoryDialog.dismiss());
        createDirectoryDialog.findViewById(R.id.new_directory_create).setOnClickListener(v -> {
            EditText namer = createDirectoryDialog.findViewById(R.id.new_directory_name);
            var name = namer.getText().toString().trim();
            if (name.length() == 0 || name.contains("/")) {
                ToastHelper.showShort(activity, "Invalid name");
                return;
            }
            namer.setText("");
            var folder = new File(activity.currentState.filePath, name);
            if (!folder.exists()) {
                folder.mkdirs();
                activity.listItem(activity.currentState.filePath);
            } else {
                ToastHelper.showShort(activity, "Folder already exists");
            }
            createDirectoryDialog.dismiss();
        });
    }

    /** creates an empty file; the name is used exactly as typed, extension included */
    private void setupCreateItemDialog() {
        createItemDialog = new Dialog(activity, activity.getCurrentDialogTheme());
        createItemDialog.setTitle("Create new item");
        createItemDialog.setContentView(R.layout.new_directory);
        ((EditText) createItemDialog.findViewById(R.id.new_directory_name)).setHint("Enter full name, e.g. notes.txt");
        createItemDialog.findViewById(R.id.new_directory_cancel).setOnClickListener(v -> createItemDialog.dismiss());
        createItemDialog.findViewById(R.id.new_directory_create).setOnClickListener(v -> {
            EditText namer = createItemDialog.findViewById(R.id.new_directory_name);
            var name = namer.getText().toString().trim();
            if (name.length() == 0 || name.contains("/")) {
                ToastHelper.showShort(activity, "Invalid name");
                return;
            }
            var item = new File(activity.currentState.filePath, name);
            if (item.exists()) {
                ToastHelper.showShort(activity, "Already exists");
                return;
            }
            try {
                if (!item.createNewFile()) {
                    ToastHelper.showShort(activity, "Could not create item");
                    return;
                }
            } catch (java.io.IOException e) {
                ToastHelper.showShort(activity, "Could not create item");
                return;
            }
            namer.setText("");
            activity.listItem(activity.currentState.filePath);
            createItemDialog.dismiss();
        });
    }


}
