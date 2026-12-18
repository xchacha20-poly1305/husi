package husilint_test

import (
	"testing"

	"github.com/xchacha20-poly1305/husi/libcore/tools/husilint"
	"golang.org/x/tools/go/analysis/analysistest"
)

func TestPreferSet(t *testing.T) {
	testdata := analysistest.TestData()
	analysistest.Run(t, testdata, husilint.PreferSetAnalyzer, "a")
}
