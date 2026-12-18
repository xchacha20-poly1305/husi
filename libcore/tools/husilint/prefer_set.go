package husilint

import (
	"go/ast"
	"go/types"

	"golang.org/x/tools/go/analysis"
	"golang.org/x/tools/go/analysis/passes/inspect"
	"golang.org/x/tools/go/ast/inspector"
)

const preferSetMessage = "prefer set.Set[T] from golang.org/x/exp/collection/set over %s"

// PreferSetAnalyzer flags map[T]bool and map[T]struct{} used to represent sets.
var PreferSetAnalyzer = &analysis.Analyzer{
	Name:     "prefer_set",
	Doc:      "reports map[T]bool and map[T]struct{} in favor of set.Set[T]",
	Requires: []*analysis.Analyzer{inspect.Analyzer},
	Run:      runPreferSet,
}

func runPreferSet(pass *analysis.Pass) (any, error) {
	nodeInspector := pass.ResultOf[inspect.Analyzer].(*inspector.Inspector)
	nodeFilter := []ast.Node{(*ast.MapType)(nil)}

	nodeInspector.Preorder(nodeFilter, func(node ast.Node) {
		mapType := node.(*ast.MapType)
		resolved := pass.TypesInfo.TypeOf(mapType)
		typedMap, ok := resolved.(*types.Map)
		if !ok {
			return
		}

		switch elem := typedMap.Elem().Underlying().(type) {
		case *types.Basic:
			if elem.Kind() == types.Bool {
				pass.Reportf(mapType.Pos(), preferSetMessage, "map[T]bool")
			}
		case *types.Struct:
			if elem.NumFields() == 0 {
				pass.Reportf(mapType.Pos(), preferSetMessage, "map[T]struct{}")
			}
		}
	})

	return nil, nil
}
