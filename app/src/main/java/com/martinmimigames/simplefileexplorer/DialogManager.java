package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.widget.EditText;
import com.martinmimigames.simplefileexplorer.layout.DeleteConfirmationDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.DetailsDialogContainer;
import mg.utils.clipboard.v1.ClipBoard;
import mg.utils.notify.ToastHelper;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.concurrent.Future;

final class DialogManager {
    private final MainActivity activity;
    private Future<?> md5Calculator;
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
        setupDetailsDialog();
        setupRenameDialog();
        setupDeleteDialog();
        setupCreateDirectoryDialog();
        setupCreateItemDialog();
    }

    private DetailsDialogContainer detailsContainer;

    private void setupDetailsDialog() {
        detailsDialog = new PopupDialog(activity);
        detailsContainer = new DetailsDialogContainer(activity);
        detailsDialog.setContentView(detailsContainer.base);
        detailsDialog.setOnCancelListener(d -> {
            detailsDialog.dismiss();
            if (md5Calculator != null) md5Calculator.cancel(true);
        });
    }

    void showDetails(final File file) {
        detailsDialog.show();
        detailsDialog.setTitle("Details: " + file.getName());
        detailsContainer.size.setText("Size: " + FileOperation.getReadableMemorySize(file.length()) + " (" + file.length() + "B)");
        detailsContainer.lastModified.setText("Last modified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(file.lastModified()));
        if (file.isDirectory()) {
            detailsContainer.mime.setText("Type: folder");
            detailsContainer.md5.setText("MD5: n/a for folders");
            return;
        }
        detailsContainer.mime.setText("MIME type: " + FileProvider.getFileType(file));
        detailsContainer.md5.setText("MD5: calculating...");
        if (md5Calculator != null) md5Calculator.cancel(true);
        md5Calculator = activity.executor.submit(() -> {
            String md5hash = FileOperation.getMD5(activity, file);
            // returns null if some error happened or interruption
            if (md5hash == null) return;
            activity.runOnUiThread(() -> {
                detailsContainer.md5.setText("MD5: " + md5hash);
                detailsContainer.copyMd5.setOnClickListener((b2) -> {
                    ClipBoard.copyText(activity, md5hash);
                    ToastHelper.showShort(activity, "copied");
                });
                detailsContainer.checkMd5.setOnClickListener((b2) -> {
                    if (ClipBoard.getClipboardText(activity).equalsIgnoreCase(md5hash)) {
                        ToastHelper.showShort(activity, "MD5 match");
                    } else {
                        ToastHelper.showShort(activity, "MD5 mismatch");
                    }
                });
            });
        });
    }


    private void setupRenameDialog() {
        renameDialog = new PopupDialog(activity);
        renameDialog.setTitle("Rename File/Folder");
        renameDialog.setContentView(R.layout.rename_confirmation);
        activity.styleAsPairRow(renameDialog.findViewById(R.id.rename_rename));
        activity.styleAsPairRow(renameDialog.findViewById(R.id.rename_cancel));
        activity.styleAsRow(renameDialog.findViewById(R.id.rename_rename));
        activity.styleAsRow(renameDialog.findViewById(R.id.rename_cancel));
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
                            if (FileOperation.exists(dst) && !dst.equals(src)) {
                                showRenameError(name + " already exists");
                                return;
                            }
                            if (!dst.equals(src) && !FileOperation.move(src, dst)) {
                                showRenameError("Could not rename");
                                return;
                            }
                            renameDialog.dismiss();
                            Haptics.one(activity);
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
        deleteConfirmationDialog = new PopupDialog(activity);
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
                Haptics.two(activity);
                activity.listItem(activity.currentState.filePath);
            });
        });
        deleteConfirmationDialogContainer.cancel.setOnClickListener(v -> {
            deleteConfirmationDialog.dismiss();
            activity.currentState.changeTo(AppState.Mode.IDLE);
        });
    }


    private void setupCreateDirectoryDialog() {
        createDirectoryDialog = new PopupDialog(activity);
        createDirectoryDialog.setTitle("Create new folder");
        createDirectoryDialog.setContentView(R.layout.new_directory);
        activity.styleAsPairRow(createDirectoryDialog.findViewById(R.id.new_directory_create));
        activity.styleAsPairRow(createDirectoryDialog.findViewById(R.id.new_directory_cancel));
        activity.styleAsRow(createDirectoryDialog.findViewById(R.id.new_directory_create));
        activity.styleAsRow(createDirectoryDialog.findViewById(R.id.new_directory_cancel));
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
            if (!FileOperation.exists(folder)) {
                if (!FileOperation.makeFolder(folder))
                    ToastHelper.showShort(activity, "Could not create folder");
                activity.listItem(activity.currentState.filePath);
            } else {
                ToastHelper.showShort(activity, "Folder already exists");
            }
            createDirectoryDialog.dismiss();
        });
    }

    /** creates an empty file; the name is used exactly as typed, extension included */
    private void setupCreateItemDialog() {
        createItemDialog = new PopupDialog(activity);
        createItemDialog.setTitle("Create new item");
        createItemDialog.setContentView(R.layout.new_directory);
        activity.styleAsPairRow(createItemDialog.findViewById(R.id.new_directory_create));
        activity.styleAsPairRow(createItemDialog.findViewById(R.id.new_directory_cancel));
        activity.styleAsRow(createItemDialog.findViewById(R.id.new_directory_create));
        activity.styleAsRow(createItemDialog.findViewById(R.id.new_directory_cancel));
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
            if (FileOperation.exists(item)) {
                ToastHelper.showShort(activity, "Already exists");
                return;
            }
            if (!FileOperation.makeFile(item)) {
                ToastHelper.showShort(activity, "Could not create item");
                return;
            }
            namer.setText("");
            activity.listItem(activity.currentState.filePath);
            createItemDialog.dismiss();
        });
    }


}
