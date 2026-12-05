#!/usr/bin/env python3
"""Plots runs/<run>/fitness.csv.

One run: best, mean and test fitness and the genome sizes, saved as runs/<run>/fitness.png, and, if the run has
runs/<run>/opponents.csv, the mean score share of the population against each opponent, saved as
runs/<run>/opponents.png, and, if the run has a hall of fame, how the population does against it, saved as
runs/<run>/hall.png, and, if the run uses the novelty search, the behaviour of the population, saved as
runs/<run>/novelty.png.
Several runs: their test fitness on one chart, saved as runs/compare.png (or the file given with -o).

    tools/plot-fitness.py runs/20261203-024344
    tools/plot-fitness.py runs/20261202-213559 runs/20261203-024344 -o /tmp/compare.png
"""
import argparse
import csv
import os
import subprocess
import sys

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt


def read_csv(path):
    with open(path) as f:
        rows = list(csv.DictReader(f))
    return {name: [float(r[name]) for r in rows] for name in rows[0]} if rows else {}


def read(run):
    with open(os.path.join(run, "fitness.csv")) as f:
        rows = list(csv.DictReader(f))
    column = lambda name: [float(r[name]) if r[name] else None for r in rows]
    return {name: column(name) for name in rows[0]} if rows else {}


def points(data, name):
    return zip(*[(g, v) for g, v in zip(data["generation"], data[name]) if v is not None]) if data else ([], [])


def plot_run(run, out):
    data = read(run)
    fig, fitness = plt.subplots(figsize=(11, 6))
    for name, style in (("best", "-"), ("mean", "-"), ("test", "o-")):
        fitness.plot(*points(data, name), style, label=name, markersize=3)
    fitness.set_xlabel("generation")
    fitness.set_ylabel("fitness (score share)")
    fitness.grid(alpha=0.3)
    size = fitness.twinx()
    cma = os.path.join(run, "cma.csv")
    if os.path.exists(cma):
        # A network run (sep-CMA-ES): the step size and the spread of the weights instead of the program sizes.
        steps = read_csv(cma)
        size.plot(steps["generation"], steps["sigma"], color="black", alpha=0.4, linewidth=0.8, label="sigma")
        size.plot(steps["generation"], steps["median_deviation"], color="grey", alpha=0.4, linewidth=0.8,
                  label="median weight deviation")
        size.set_ylabel("step size")
    else:
        size.plot(*points(data, "best_size"), color="grey", alpha=0.4, linewidth=0.8, label="best size")
        size.plot(*points(data, "mean_size"), color="black", alpha=0.4, linewidth=0.8, label="mean size")
        size.set_ylabel("instructions")
    lines = fitness.get_legend_handles_labels()[0] + size.get_legend_handles_labels()[0]
    fitness.legend(lines, [l.get_label() for l in lines], loc="lower right")
    fitness.set_title(os.path.basename(os.path.normpath(run)))
    fig.tight_layout()
    fig.savefig(out, dpi=120)


def plot_opponents(run, out):
    with open(os.path.join(run, "opponents.csv")) as f:
        rows = list(csv.reader(f))
    names = rows[0][2:]
    mean = [r for r in rows[1:] if r[1] == "mean"]
    if not mean:
        return False
    generations = [int(r[0]) for r in mean]
    fig, ax = plt.subplots(figsize=(13, 7))
    colors = plt.get_cmap("tab20").colors + plt.get_cmap("Dark2").colors
    for o, name in enumerate(names):
        short = name.split(" ")[0].split(".")[-1]
        ax.plot(generations, [float(r[o + 2]) for r in mean], color=colors[o % len(colors)],
                linestyle="-" if o < 20 else "--", linewidth=1, label=short)
    ax.set_xlabel("generation")
    ax.set_ylabel("mean score share of the population")
    ax.grid(alpha=0.3)
    ax.legend(loc="center left", bbox_to_anchor=(1, 0.5), fontsize=8)
    ax.set_title(os.path.basename(os.path.normpath(run)) + ": against each opponent")
    fig.tight_layout()
    fig.savefig(out, dpi=120)
    return True


def plot_hall(run, out):
    data = read_csv(os.path.join(run, "hall.csv"))
    fig, ax = plt.subplots(figsize=(11, 6))
    ax.plot(data["generation"], data["mean_vs_hall"], label="population mean vs hall")
    ax.plot(data["generation"], data["best_vs_hall"], alpha=0.5, label="best vs hall")
    ax.set_xlabel("generation")
    ax.set_ylabel("score share against the hall of fame")
    ax.grid(alpha=0.3)
    size = ax.twinx()
    size.plot(data["generation"], data["hall_size"], color="grey", alpha=0.6, label="hall size")
    size.set_ylabel("robots in the hall")
    lines = ax.get_legend_handles_labels()[0] + size.get_legend_handles_labels()[0]
    ax.legend(lines, [l.get_label() for l in lines], loc="lower right")
    ax.set_title(os.path.basename(os.path.normpath(run)) + ": hall of fame")
    fig.tight_layout()
    fig.savefig(out, dpi=120)


def plot_novelty(run, out):
    data = read_csv(os.path.join(run, "novelty.csv"))
    names = [n[len("mean_"):] for n in data if n.startswith("mean_") and n != "mean_novelty"]
    fig, (behaviour, novelty) = plt.subplots(2, 1, figsize=(12, 9), sharex=True, gridspec_kw={"height_ratios": [3, 1]})
    colors = plt.get_cmap("tab10").colors
    for i, name in enumerate(names):
        behaviour.plot(data["generation"], data["mean_" + name], color=colors[i % 10], label=name)
        behaviour.plot(data["generation"], data["best_" + name], color=colors[i % 10], alpha=0.3, linewidth=0.7)
    behaviour.set_ylabel("behaviour: population mean (bold), best robot (thin)")
    behaviour.grid(alpha=0.3)
    behaviour.legend(loc="center left", bbox_to_anchor=(1, 0.5), fontsize=8)
    behaviour.set_title(os.path.basename(os.path.normpath(run)) + ": behaviour")
    novelty.plot(data["generation"], data["mean_novelty"], color="black", label="mean novelty")
    novelty.set_xlabel("generation")
    novelty.set_ylabel("mean novelty")
    novelty.grid(alpha=0.3)
    fig.tight_layout()
    fig.savefig(out, dpi=120)


def plot_compare(runs, out):
    fig, ax = plt.subplots(figsize=(11, 6))
    for run in runs:
        ax.plot(*points(read(run), "test"), "o-", markersize=3, label=os.path.basename(os.path.normpath(run)))
    ax.set_xlabel("generation")
    ax.set_ylabel("test fitness (score share)")
    ax.grid(alpha=0.3)
    ax.legend(loc="lower right")
    fig.tight_layout()
    fig.savefig(out, dpi=120)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("runs", nargs="+", help="run directories")
    parser.add_argument("-o", "--output", help="the image file")
    parser.add_argument("--no-open", action="store_true", help="do not open the image")
    args = parser.parse_args()
    if len(args.runs) == 1:
        out = args.output or os.path.join(args.runs[0], "fitness.png")
        plot_run(args.runs[0], out)
        opponents = os.path.join(args.runs[0], "opponents.png")
        if os.path.exists(os.path.join(args.runs[0], "opponents.csv")) and plot_opponents(args.runs[0], opponents):
            print(opponents)
            if not args.no_open and sys.platform == "darwin":
                subprocess.run(["open", opponents])
        if os.path.exists(os.path.join(args.runs[0], "novelty.csv")):
            novelty = os.path.join(args.runs[0], "novelty.png")
            plot_novelty(args.runs[0], novelty)
            print(novelty)
            if not args.no_open and sys.platform == "darwin":
                subprocess.run(["open", novelty])
        if os.path.exists(os.path.join(args.runs[0], "hall.csv")):
            hall = os.path.join(args.runs[0], "hall.png")
            plot_hall(args.runs[0], hall)
            print(hall)
            if not args.no_open and sys.platform == "darwin":
                subprocess.run(["open", hall])
    else:
        out = args.output or os.path.join(os.path.dirname(os.path.normpath(args.runs[0])), "compare.png")
        plot_compare(args.runs, out)
    print(out)
    if not args.no_open and sys.platform == "darwin":
        subprocess.run(["open", out])


if __name__ == "__main__":
    main()
