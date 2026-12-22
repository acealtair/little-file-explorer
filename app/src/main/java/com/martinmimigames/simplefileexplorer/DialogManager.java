package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.widget.EditText;
import com.martinmimigames.simplefileexplorer.layout.DeleteConfirmationDialogContainer;
import com.martinmimigames.simplefileexplorer.layout.DetailsDialogContainer;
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

    /** counts of everything below the given files, filled in by a background thread */
    private static void measure(final File f, final long[] out, final int depth) {
        if (f.isDirectory()) {
            if (depth > 0) out[2]++;
            if (depth > 40) return;
            try {
                if (depth > 0 && !f.getCanonicalPath().equals(f.getAbsolutePath())) return; // links are not followed
            } catch (java.io.IOException e) {
                return;
            }
            final File[] kids = f.listFiles();
            if (kids != null) for (final File k : kids) measure(k, out, depth + 1);
        } else {
            out[0] += f.length();
            out[1]++;
        }
    }

    void showDetails(final File file) {
        showDetails(java.util.Collections.singletonList(file));
    }

    /** one item: everything; several: only the combined size and content */
    void showDetails(final java.util.List<File> files) {
        final boolean single = files.size() == 1;
        final File file = files.get(0);
        final boolean folder = single && file.isDirectory();
        detailsDialog.show();
        detailsDialog.setTitle(single ? "Details: " + file.getName() : "Details: " + files.size() + " items");
        if (md5Calculator != null) md5Calculator.cancel(true);
        final boolean wide = !single || folder;
        detailsContainer.lastModified.setVisibility(single ? View.VISIBLE : View.GONE);
        detailsContainer.mime.setVisibility(single ? View.VISIBLE : View.GONE);
        detailsContainer.content.setVisibility(wide ? View.VISIBLE : View.GONE);
        detailsContainer.md5.setVisibility(single && !folder ? View.VISIBLE : View.GONE);
        detailsContainer.buttons.setVisibility(single && !folder ? View.VISIBLE : View.GONE);
        if (single) {
            detailsContainer.lastModified.setText("Last modified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(file.lastModified()));
            detailsContainer.mime.setText(folder ? "Type: folder" : "MIME type: " + FileProvider.getFileType(file));
        }
        if (!wide) {
            detailsContainer.size.setText("Size: " + FileOperation.getReadableMemorySize(file.length()) + " (" + file.length() + "B)");
            detailsContainer.md5.setText("MD5: calculating...");
            md5Calculator = activity.executor.submit(() -> {
                String md5hash = FileOperation.getMD5(activity, file);
                if (md5hash == null) return;
                activity.runOnUiThread(() -> {
                    detailsContainer.md5.setText("MD5: " + md5hash);
                    detailsContainer.copyMd5.setOnClickListener((b2) -> {
                        Utils.copyText(activity, md5hash);
                        Utils.showShort(activity, "copied");
                    });
                    detailsContainer.checkMd5.setOnClickListener((b2) -> {
                        Utils.showShort(activity, Utils.getClipboardText(activity).equalsIgnoreCase(md5hash)
                                ? "MD5 match" : "MD5 mismatch");
                    });
                });
            });
            return;
        }
        detailsContainer.size.setText("Size: counting...");
        detailsContainer.content.setText("Content: counting...");
        final java.util.ArrayList<File> copy = new java.util.ArrayList<>(files);
        md5Calculator = activity.executor.submit(() -> {
            final long[] total = new long[3];
            for (final File f : copy) {
                if (Thread.currentThread().isInterrupted()) return;
                // a selected folder is not counted as a "subfolder" of itself, but a selected file counts
                final long[] one = new long[3];
                measure(f, one, 0);
                total[0] += one[0];
                total[1] += one[1];
                total[2] += one[2];
            }
            activity.runOnUiThread(() -> {
                detailsContainer.size.setText("Size: " + FileOperation.getReadableMemorySize(total[0]) + " (" + total[0] + "B)");
                detailsContainer.content.setText("Content: " + total[1] + (total[1] == 1 ? " file, " : " files, ")
                        + total[2] + (total[2] == 1 ? " folder" : " folders"));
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
            final java.util.ArrayList<File> doomed = new java.util.ArrayList<>();
            for (File file : activity.getSelectedFiles()) doomed.add(file);
            activity.currentState.changeTo(AppState.Mode.IDLE);
            Operations.run(activity, "Deleting", true, progress -> {
                long total = 0;
                for (File file : doomed) total += FileOperation.nodes(file);
                progress.total = Math.max(1, total);
                for (File file : doomed) {
                    if (progress.cancelled) break;
                    if (!FileOperation.delete(file) && !progress.cancelled)
                        Utils.showShort(activity, "Failed to delete " + file.getName());
                }
            }, ok -> {
                if (ok) {
                    Haptics.two(activity);
                    Utils.showShort(activity, "Deleted " + doomed.size() + (doomed.size() == 1 ? " item" : " items"));
                }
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
                Utils.showShort(activity, "Invalid name");
                return;
            }
            namer.setText("");
            var folder = new File(activity.currentState.filePath, name);
            if (!FileOperation.exists(folder)) {
                if (!FileOperation.makeFolder(folder))
                    Utils.showShort(activity, "Could not create folder");
                activity.listItem(activity.currentState.filePath);
            } else {
                Utils.showShort(activity, "Folder already exists");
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
                Utils.showShort(activity, "Invalid name");
                return;
            }
            var item = new File(activity.currentState.filePath, name);
            if (FileOperation.exists(item)) {
                Utils.showShort(activity, "Already exists");
                return;
            }
            if (!FileOperation.makeFile(item)) {
                Utils.showShort(activity, "Could not create item");
                return;
            }
            namer.setText("");
            activity.listItem(activity.currentState.filePath);
            createItemDialog.dismiss();
        });
    }


}
