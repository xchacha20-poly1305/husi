package husilint

import (
	"github.com/golangci/plugin-module-register/register"
	"golang.org/x/tools/go/analysis"
)

func init() {
	register.Plugin("prefer_set", newPreferSetPlugin)
}

type preferSetPlugin struct{}

func newPreferSetPlugin(_ any) (register.LinterPlugin, error) {
	return &preferSetPlugin{}, nil
}

func (*preferSetPlugin) BuildAnalyzers() ([]*analysis.Analyzer, error) {
	return []*analysis.Analyzer{PreferSetAnalyzer}, nil
}

func (*preferSetPlugin) GetLoadMode() string {
	return register.LoadModeTypesInfo
}
