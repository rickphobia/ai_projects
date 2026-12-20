"""Print one CI job ID per line or a single diagnostic for after-merge.sh."""

import re
import sys

import yaml


class WorkflowLoader(yaml.BaseLoader):
    """Load only strings and collections, refusing ambiguous mappings."""

    def construct_mapping(self, node: yaml.MappingNode, deep: bool = False) -> dict:
        mapping = super().construct_mapping(node, deep)
        if len(mapping) != len(node.value):
            sys.exit(f"duplicate key in mapping at line {node.start_mark.line + 1}")
        return mapping


def main() -> None:
    try:
        workflow = yaml.load(sys.stdin, Loader=WorkflowLoader)
    except yaml.YAMLError as error:
        sys.exit(f"invalid YAML ({type(error).__name__})")
    jobs = workflow.get("jobs") if isinstance(workflow, dict) else None
    if not isinstance(jobs, dict) or not jobs:
        sys.exit("no jobs mapping or no jobs")
    for name, job in jobs.items():
        if not re.fullmatch(r"[a-zA-Z_][a-zA-Z0-9_-]*", name) or not isinstance(job, dict):
            sys.exit("invalid job ID or definition")
    print("\n".join(jobs))


if __name__ == "__main__":
    main()
