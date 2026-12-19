using System.Collections;
using System.Globalization;

namespace Xunit
{
    [AttributeUsage(AttributeTargets.Method)]
    public class FactAttribute : Attribute
    {
        public string? Skip { get; set; }
    }

    [AttributeUsage(AttributeTargets.Method)]
    public sealed class TheoryAttribute : FactAttribute
    {
    }

    [AttributeUsage(AttributeTargets.Method, AllowMultiple = true)]
    public sealed class InlineDataAttribute : Attribute
    {
        public InlineDataAttribute(params object?[]? data) => Data = data ?? new object?[] { null };

        public object?[] Data { get; }
    }

    public class XunitException : Exception
    {
        public XunitException(string message) : base(message) { }
    }

    /// <summary>The parts of xunit's Assert that the tests use.</summary>
    public static class Assert
    {
        static string Show(object? value) =>
            value switch
            {
                null => "null",
                string s => $"\"{s}\"",
                IEnumerable items => "[" + string.Join(", ", items.Cast<object?>().Select(Show)) + "]",
                _ => Convert.ToString(value, CultureInfo.InvariantCulture) ?? ""
            };

        static bool AreSame(object? a, object? b)
        {
            if (a is string || b is string || !(a is IEnumerable ea && b is IEnumerable eb))
                return Equals(a, b);

            var x = ea.Cast<object?>().ToList();
            var y = eb.Cast<object?>().ToList();
            return x.Count == y.Count && x.Zip(y).All(p => AreSame(p.First, p.Second));
        }

        static void Fail(string message) => throw new XunitException(message);

        public static void Equal<T>(T expected, T actual)
        {
            if (!AreSame(expected, actual))
                Fail($"Expected: {Show(expected)}\n  Actual:   {Show(actual)}");
        }

        public static void Equal(double expected, double actual, int precision)
        {
            if (Math.Round(expected, precision) != Math.Round(actual, precision))
                Fail($"Expected: {expected} (to {precision} places)\n  Actual:   {actual}");
        }

        public static void NotEqual<T>(T expected, T actual)
        {
            if (AreSame(expected, actual))
                Fail($"Did not expect: {Show(actual)}");
        }

        public static void True(bool condition, string? message = null)
        {
            if (!condition) Fail(message ?? "Expected true");
        }

        public static void False(bool condition, string? message = null)
        {
            if (condition) Fail(message ?? "Expected false");
        }

        public static void Null(object? value)
        {
            if (value != null) Fail($"Expected null, got {Show(value)}");
        }

        public static void NotNull(object? value)
        {
            if (value == null) Fail("Expected something, got null");
        }

        public static void Same(object? expected, object? actual)
        {
            if (!ReferenceEquals(expected, actual)) Fail("Expected the same object");
        }

        public static void Empty(IEnumerable collection)
        {
            if (collection.Cast<object?>().Any()) Fail($"Expected empty, got {Show(collection)}");
        }

        public static T Single<T>(IEnumerable<T> collection)
        {
            var items = collection.ToList();
            if (items.Count != 1) Fail($"Expected one item, got {items.Count}: {Show(items)}");
            return items[0];
        }

        public static void InRange<T>(T actual, T low, T high) where T : IComparable
        {
            if (actual.CompareTo(low) < 0 || actual.CompareTo(high) > 0)
                Fail($"Expected {Show(actual)} between {Show(low)} and {Show(high)}");
        }

        public static void Contains<T>(T expected, IEnumerable<T> collection)
        {
            if (!collection.Any(i => AreSame(expected, i))) Fail($"{Show(expected)} not found in {Show(collection)}");
        }

        public static void Contains(string expected, string? actual)
        {
            if (actual == null || !actual.Contains(expected, StringComparison.Ordinal))
                Fail($"\"{expected}\" not found in {Show(actual)}");
        }

        public static void DoesNotContain<T>(T expected, IEnumerable<T> collection)
        {
            if (collection.Any(i => AreSame(expected, i))) Fail($"{Show(expected)} was found in {Show(collection)}");
        }

        public static void Contains<T>(IEnumerable<T> collection, Predicate<T> filter)
        {
            if (!collection.Any(i => filter(i))) Fail($"Nothing matched in {Show(collection)}");
        }

        public static void DoesNotContain<T>(IEnumerable<T> collection, Predicate<T> filter)
        {
            if (collection.Any(i => filter(i))) Fail($"Something matched in {Show(collection)}");
        }

        public static void DoesNotContain(string expected, string? actual)
        {
            if (actual != null && actual.Contains(expected, StringComparison.Ordinal))
                Fail($"\"{expected}\" was found in {Show(actual)}");
        }

        public static void All<T>(IEnumerable<T> collection, Action<T> check)
        {
            foreach (var item in collection) check(item);
        }
    }
}
