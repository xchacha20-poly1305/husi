//go:build !android

package main

import (
	"os"

	"github.com/sagernet/sing/common"

	"github.com/spf13/cobra"
	"github.com/xchacha20-poly1305/husi/libcore/v2/appupdate"
)

func newApplyUpdateCommand() *cobra.Command {
	var options appupdate.Options
	command := &cobra.Command{
		Use:   "apply-update",
		Short: "Apply a downloaded desktop application update",
		Args:  cobra.NoArgs,
		RunE: func(command *cobra.Command, _ []string) error {
			appupdate.IgnoreHangup()
			ctx := command.Context()
			if options.LogFile != "" {
				factory := setupLogger(ctx, options.LogFile)
				defer func() {
					_ = factory.Close()
					if options.WorkDir != "" {
						_ = os.RemoveAll(options.WorkDir)
					}
				}()
			}
			return appupdate.Apply(ctx, options)
		},
	}
	flags := command.Flags()
	flags.StringVar(&options.Kind, "kind", "", "update package kind (appimage, linux-tarball, windows-msi, windows-zip)")
	flags.StringVar(&options.PackagePath, "package", "", "path to the downloaded update package")
	flags.StringVar(&options.Destination, "destination", "", "destination file path (for appimage)")
	flags.StringVar(&options.AppRoot, "app-root", "", "installed application root directory")
	flags.StringVar(&options.LauncherPath, "launcher", "", "launcher executable path to relaunch")
	flags.IntVar(&options.WaitPID, "wait-pid", 0, "PID of the running application process to wait for")
	flags.BoolVar(&options.AlreadyReplaced, "already-replaced", false, "whether the package was already placed at destination")
	flags.BoolVar(&options.Restart, "restart", true, "relaunch the application after applying the update")
	flags.StringVar(&options.LogFile, "log-file", "", "log file path for update diagnostics")
	flags.StringVar(&options.WorkDir, "work-dir", "", "temporary working directory to clean up after update")
	common.Must(command.MarkFlagRequired("kind"))
	return command
}
