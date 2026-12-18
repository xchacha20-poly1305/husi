package a

type emptyStruct struct{}

func bad() {
	_ = make(map[string]bool)         // want "prefer set.Set\\[T\\] from golang.org/x/exp/collection/set over map\\[T\\]bool"
	_ = make(map[int]struct{})        // want "prefer set.Set\\[T\\] from golang.org/x/exp/collection/set over map\\[T\\]struct\\{\\}"
	_ = map[string]emptyStruct{}      // want "prefer set.Set\\[T\\] from golang.org/x/exp/collection/set over map\\[T\\]struct\\{\\}"
	var seen map[string]bool          // want "prefer set.Set\\[T\\] from golang.org/x/exp/collection/set over map\\[T\\]bool"
	_ = seen
}

func good() {
	_ = make(map[string]int)
	_ = make(map[string]string)
	type entry struct{ count int }
	_ = make(map[string]entry)
}
